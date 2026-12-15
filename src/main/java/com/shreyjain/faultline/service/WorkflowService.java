package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.*;
import com.shreyjain.faultline.domain.*;
import com.shreyjain.faultline.error.ApiErrors.BadRequest;
import com.shreyjain.faultline.error.ApiErrors.NotFound;
import com.shreyjain.faultline.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class WorkflowService {
    private final WorkflowRepository workflows;
    private final TaskRepository tasks;
    private final TaskDependencyRepository dependencies;
    private final DagValidator validator;
    private final EventService events;

    public WorkflowService(WorkflowRepository workflows, TaskRepository tasks,
                           TaskDependencyRepository dependencies, DagValidator validator,
                           EventService events) {
        this.workflows = workflows;
        this.tasks = tasks;
        this.dependencies = dependencies;
        this.validator = validator;
        this.events = events;
    }

    @Transactional
    public WorkflowResponse create(CreateWorkflowRequest request) {
        Optional<WorkflowEntity> existing = workflows.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) return response(existing.get());
        validator.validate(request.tasks());

        WorkflowEntity workflow = new WorkflowEntity();
        workflow.setName(request.name());
        workflow.setIdempotencyKey(request.idempotencyKey());
        workflows.save(workflow);

        Map<String, TaskEntity> byKey = new LinkedHashMap<>();
        for (CreateTaskRequest item : request.tasks()) {
            TaskEntity task = new TaskEntity();
            task.setWorkflow(workflow);
            task.setTaskKey(item.key());
            task.setTaskType(item.type().trim().toUpperCase(Locale.ROOT));
            task.setPayload(item.payload());
            task.setMaxAttempts(item.maxAttempts());
            tasks.save(task);
            byKey.put(item.key(), task);
        }
        for (CreateTaskRequest item : request.tasks()) {
            for (String parent : item.dependsOn()) {
                TaskDependencyEntity dependency = new TaskDependencyEntity();
                dependency.setTask(byKey.get(item.key()));
                dependency.setDependsOnTask(byKey.get(parent));
                dependencies.save(dependency);
            }
        }
        events.record(workflow.getId(), null, EventType.WORKFLOW_CREATED,
                "Workflow created with " + request.tasks().size() + " tasks");
        return response(workflow);
    }

    @Transactional(readOnly = true)
    public WorkflowResponse get(UUID id) { return response(require(id)); }

    @Transactional
    public WorkflowResponse start(UUID id) {
        WorkflowEntity workflow = requireForUpdate(id);

        if (workflow.getStatus() == WorkflowStatus.RUNNING) {
            return response(workflow);
        }

        if (workflow.getStatus() != WorkflowStatus.CREATED) {
            throw new BadRequest(
                    "Only newly created workflows can be started. "
                    + "Failed or completed workflows must be replayed.");
        }
        workflow.setStatus(WorkflowStatus.RUNNING);
        workflows.save(workflow);
        events.record(id, null, EventType.WORKFLOW_STARTED, "Workflow execution started");
        return response(workflow);
    }

    @Transactional(readOnly = true)
    public ReplayPlanResponse replayPlan(UUID id) {
        require(id);
        List<TaskEntity> workflowTasks = tasks.findByWorkflowIdOrderByTaskKeyAsc(id);
        Map<String, List<String>> graph = new HashMap<>();
        workflowTasks.forEach(task -> graph.put(task.getTaskKey(), new ArrayList<>()));
        dependencies.findAllForWorkflow(id).forEach(dep ->
                graph.get(dep.getTask().getTaskKey()).add(dep.getDependsOnTask().getTaskKey()));
        return new ReplayPlanResponse(id, validator.stableTopologicalOrder(graph.keySet(), graph));
    }

    @Transactional
    public WorkflowResponse replay(UUID id) {
        WorkflowEntity workflow = requireForUpdate(id);

        if (workflow.getStatus() == WorkflowStatus.RUNNING
                || workflow.getStatus() == WorkflowStatus.CREATED) {
            throw new BadRequest(
                    "Only completed or failed workflows can be replayed");
        }

        boolean activeTasks = tasks
                .findByWorkflowIdOrderByTaskKeyAsc(id)
                .stream()
                .anyMatch(task -> task.getStatus() == TaskStatus.RUNNING);

        if (activeTasks) {
            throw new BadRequest(
                    "Cannot replay while tasks are still executing");
        }

        ReplayPlanResponse plan = replayPlan(id);
        List<TaskEntity> workflowTasks = tasks.findByWorkflowIdOrderByTaskKeyAsc(id);
        for (TaskEntity task : workflowTasks) {
            task.setStatus(TaskStatus.PENDING);
            task.setAttemptCount(0);
            task.setExecutionToken(null);
            task.setExecutionDeadline(null);
            task.setNextAttemptAt(null);
            task.setResult(null);
            task.setError(null);
        }
        tasks.saveAll(workflowTasks);
        workflow.setStatus(WorkflowStatus.RUNNING);
        workflows.save(workflow);
        events.record(id, null, EventType.WORKFLOW_REPLAYED,
                "Replay order: " + String.join(" -> ", plan.deterministicTaskOrder()));
        return response(workflow);
    }



    @Transactional
    public WorkflowResponse resume(UUID id) {
        WorkflowEntity workflow = requireForUpdate(id);

        if (workflow.getStatus() != WorkflowStatus.FAILED) {
            throw new BadRequest(
                    "Only failed workflows can be resumed");
        }

        List<TaskEntity> workflowTasks =
                tasks.findByWorkflowIdOrderByTaskKeyAsc(id);

        boolean activeTasks = workflowTasks.stream()
                .anyMatch(task ->
                        task.getStatus() == TaskStatus.RUNNING);

        if (activeTasks) {
            throw new BadRequest(
                    "Cannot resume while tasks are still executing");
        }

        int preserved = 0;
        int reset = 0;

        for (TaskEntity task : workflowTasks) {
            // Preserve successful work and its output.
            if (task.getStatus() == TaskStatus.COMPLETED) {
                preserved++;
                continue;
            }

            // Give unfinished tasks a fresh execution budget.
            task.setStatus(TaskStatus.PENDING);
            task.setAttemptCount(0);
            task.setNextAttemptAt(null);
            task.setExecutionToken(null);
            task.setExecutionDeadline(null);
            task.setResult(null);
            task.setError(null);
            reset++;
        }

        tasks.saveAll(workflowTasks);

        workflow.setStatus(WorkflowStatus.RUNNING);
        workflows.save(workflow);

        events.record(id, null, EventType.WORKFLOW_RESUMED,
                "Selective recovery: preserved " + preserved
                + " completed tasks; reset " + reset + " tasks");

        return response(workflow);
    }

    private WorkflowEntity requireForUpdate(UUID id) {
        return workflows.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFound(
                        "Workflow not found: " + id));
    }

    private WorkflowEntity require(UUID id) {
        return workflows.findById(id).orElseThrow(() -> new NotFound("Workflow not found: " + id));
    }

    private WorkflowResponse response(WorkflowEntity workflow) {
        List<TaskEntity> workflowTasks = tasks.findByWorkflowIdOrderByTaskKeyAsc(workflow.getId());
        Map<UUID, List<String>> parents = new HashMap<>();
        workflowTasks.forEach(task -> parents.put(task.getId(), new ArrayList<>()));
        dependencies.findAllForWorkflow(workflow.getId()).forEach(dep ->
                parents.get(dep.getTask().getId()).add(dep.getDependsOnTask().getTaskKey()));
        List<TaskResponse> taskResponses = workflowTasks.stream().map(task -> new TaskResponse(
                task.getId(), task.getTaskKey(), task.getTaskType(), task.getStatus(),
                task.getAttemptCount(), task.getMaxAttempts(), task.getNextAttemptAt(),
                task.getResult(), task.getError(),
                parents.getOrDefault(task.getId(), List.of()).stream().sorted().toList()
        )).toList();
        return new WorkflowResponse(workflow.getId(), workflow.getName(), workflow.getIdempotencyKey(),
                workflow.getStatus(), workflow.getCreatedAt(), workflow.getUpdatedAt(), taskResponses);
    }
}
