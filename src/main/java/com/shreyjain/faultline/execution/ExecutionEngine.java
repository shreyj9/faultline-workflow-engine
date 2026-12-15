package com.shreyjain.faultline.execution;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shreyjain.faultline.config.FaultlineProperties;
import com.shreyjain.faultline.domain.*;
import com.shreyjain.faultline.error.ApiErrors.BadRequest;
import com.shreyjain.faultline.repository.*;
import com.shreyjain.faultline.service.EventService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class ExecutionEngine {
    private ExecutionEngine() {}

    public interface LeaseService {
        boolean acquire(String key, String owner, Duration duration);
        void release(String key, String owner);
    }

    @Service
    @Profile("!test")
    public static class RedisLeaseService implements LeaseService {
        private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
                "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
                Long.class);
        private final StringRedisTemplate redis;
        public RedisLeaseService(StringRedisTemplate redis) { this.redis = redis; }
        public boolean acquire(String key, String owner, Duration duration) {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, duration));
        }
        public void release(String key, String owner) { redis.execute(RELEASE, List.of(key), owner); }
    }

    @Service
    @Profile("test")
    public static class MemoryLeaseService implements LeaseService {
        private final Map<String, Lease> leases = new ConcurrentHashMap<>();
        public boolean acquire(String key, String owner, Duration duration) {
            Instant now = Instant.now();
            Lease result = leases.compute(key, (ignored, existing) ->
                    existing == null || existing.expiresAt().isBefore(now)
                            ? new Lease(owner, now.plus(duration)) : existing);
            return result.owner().equals(owner);
        }
        public void release(String key, String owner) {
            leases.computeIfPresent(key, (ignored, existing) -> existing.owner().equals(owner) ? null : existing);
        }
        private record Lease(String owner, Instant expiresAt) {}
    }

    public interface TaskHandler { String type(); String execute(String payload) throws Exception; }

    @Component
    public static class NoopHandler implements TaskHandler {
        public String type() { return "NOOP"; }
        public String execute(String payload) { return "{\"status\":\"ok\"}"; }
    }

    @Component
    public static class EchoHandler implements TaskHandler {
        public String type() { return "ECHO"; }
        public String execute(String payload) { return payload; }
    }

    @Component
    public static class DelayHandler implements TaskHandler {
        private final ObjectMapper mapper;
        public DelayHandler(ObjectMapper mapper) { this.mapper = mapper; }
        public String type() { return "DELAY"; }
        public String execute(String payload) throws Exception {
            JsonNode node = mapper.readTree(payload);
            long millis = Math.max(0, Math.min(node.path("milliseconds").asLong(100), 2000));
            Thread.sleep(millis);
            return mapper.createObjectNode().put("sleptMilliseconds", millis).toString();
        }
    }

    @Component
    public static class FailHandler implements TaskHandler {
        public String type() { return "FAIL"; }
        public String execute(String payload) { throw new IllegalStateException("Intentional FAIL task"); }
    }

    @Component
    public static class HandlerRegistry {
        private final Map<String, TaskHandler> handlers;
        public HandlerRegistry(List<TaskHandler> values) {
            Map<String, TaskHandler> map = new HashMap<>();
            values.forEach(handler -> map.put(handler.type(), handler));
            handlers = Map.copyOf(map);
        }
        public TaskHandler require(String type) {
            TaskHandler handler = handlers.get(type.toUpperCase(Locale.ROOT));
            if (handler == null) throw new BadRequest("Unsupported task type: " + type);
            return handler;
        }
    }

    @Component
    public static class RetryPolicy {
        private final FaultlineProperties properties;
        public RetryPolicy(FaultlineProperties properties) { this.properties = properties; }
        public Duration delay(int attempt) {
            long multiplier = 1L << Math.min(Math.max(0, attempt - 1), 20);
            Duration candidate;
            try { candidate = properties.retry().baseDelay().multipliedBy(multiplier); }
            catch (ArithmeticException ignored) { candidate = properties.retry().maxDelay(); }
            return candidate.compareTo(properties.retry().maxDelay()) > 0
                    ? properties.retry().maxDelay() : candidate;
        }
    }

    public record ClaimedTask(UUID id, UUID workflowId, String key,
                              String type, String payload, int attempt,
                              int maxAttempts, String executionToken) {}

    @Service
    public static class TaskStateService {
        private final TaskRepository tasks;
        private final TaskDependencyRepository dependencies;
        private final WorkflowRepository workflows;
        private final RetryPolicy retry;
        private final FaultlineProperties properties;
        private final EventService events;

        public TaskStateService(TaskRepository tasks, TaskDependencyRepository dependencies,
                                WorkflowRepository workflows, RetryPolicy retry,
                                EventService events,
                                FaultlineProperties properties) {
            this.tasks = tasks; this.dependencies = dependencies; this.workflows = workflows;
            this.retry = retry; this.events = events;
            this.properties = properties;
        }

        @Transactional(isolation = Isolation.READ_COMMITTED)
        public Optional<ClaimedTask> claim(UUID id) {
            UUID workflowId = tasks.findWorkflowIdForTask(id)
                    .orElse(null);

            if (workflowId == null) return Optional.empty();

            WorkflowEntity workflow = workflows
                    .findByIdForUpdate(workflowId).orElseThrow();

            if (workflow.getStatus() != WorkflowStatus.RUNNING)
                return Optional.empty();

            TaskEntity task = tasks.findById(id).orElse(null);
            if (task == null || !(task.getStatus() == TaskStatus.PENDING || task.getStatus() == TaskStatus.RETRY_WAIT))
                return Optional.empty();
            if (task.getNextAttemptAt() != null && task.getNextAttemptAt().isAfter(Instant.now()))
                return Optional.empty();
            if (dependencies.countIncompleteDependencies(id) > 0) return Optional.empty();
            task.setStatus(TaskStatus.RUNNING);
            task.setExecutionToken(UUID.randomUUID().toString());
            task.setExecutionDeadline(
                    Instant.now().plus(properties.lease().duration()));
            task.setAttemptCount(task.getAttemptCount() + 1);
            task.setNextAttemptAt(null);
            tasks.save(task);
            events.record(task.getWorkflow().getId(), id, EventType.TASK_STARTED,
                    "Task " + task.getTaskKey() + " attempt " + task.getAttemptCount());
            return Optional.of(new ClaimedTask(id, task.getWorkflow().getId(), task.getTaskKey(),
                    task.getTaskType(), task.getPayload(),
                    task.getAttemptCount(), task.getMaxAttempts(),
                    task.getExecutionToken()));
        }

        @Transactional(isolation = Isolation.READ_COMMITTED)
        public void complete(ClaimedTask claimed, String result) {
            workflows.findByIdForUpdate(claimed.workflowId())
                    .orElseThrow();

            TaskEntity task = tasks.findById(claimed.id()).orElseThrow();

            if (task.getStatus() != TaskStatus.RUNNING
                    || claimed.executionToken() == null
                    || !Objects.equals(task.getExecutionToken(),
                                      claimed.executionToken())
                    || task.getExecutionDeadline() == null
                    || !task.getExecutionDeadline().isAfter(Instant.now())) {
                return;
            }
            task.setExecutionToken(null);
            task.setExecutionDeadline(null);
            task.setStatus(TaskStatus.COMPLETED);
            task.setResult(result);
            task.setError(null);
            tasks.save(task);
            events.record(claimed.workflowId(), claimed.id(), EventType.TASK_COMPLETED,
                    "Task " + claimed.key() + " completed");
            if (tasks.countByWorkflowIdAndStatusNot(claimed.workflowId(), TaskStatus.COMPLETED) == 0) {
                WorkflowEntity workflow = workflows.findById(claimed.workflowId()).orElseThrow();
                workflow.setStatus(WorkflowStatus.COMPLETED);
                workflows.save(workflow);
                events.record(claimed.workflowId(), null, EventType.WORKFLOW_COMPLETED, "All tasks completed");
            }
        }

        @Transactional(isolation = Isolation.READ_COMMITTED)
        public void fail(ClaimedTask claimed, Exception exception) {
            workflows.findByIdForUpdate(claimed.workflowId())
                    .orElseThrow();

            TaskEntity task = tasks.findById(claimed.id()).orElseThrow();

            if (task.getStatus() != TaskStatus.RUNNING
                    || claimed.executionToken() == null
                    || !Objects.equals(task.getExecutionToken(),
                                      claimed.executionToken())
                    || task.getExecutionDeadline() == null
                    || !task.getExecutionDeadline().isAfter(Instant.now())) {
                return;
            }
            String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
            recordFailure(task, claimed, message);
        }

        @Transactional(isolation = Isolation.READ_COMMITTED)
        public boolean recoverExpired(UUID id, Instant now) {
            UUID workflowId = tasks.findWorkflowIdForTask(id)
                    .orElse(null);

            if (workflowId == null) return false;

            workflows.findByIdForUpdate(workflowId).orElseThrow();

            TaskEntity task = tasks.findById(id).orElseThrow();

            if (task.getStatus() != TaskStatus.RUNNING)
                return false;

            if (task.getExecutionDeadline() != null
                    && task.getExecutionDeadline().isAfter(now))
                return false;

            ClaimedTask expired = new ClaimedTask(
                    id, workflowId, task.getTaskKey(),
                    task.getTaskType(), task.getPayload(),
                    task.getAttemptCount(), task.getMaxAttempts(),
                    task.getExecutionToken());

            events.record(workflowId, id,
                    EventType.TASK_EXECUTION_EXPIRED,
                    "Worker execution expired: " + task.getTaskKey());

            recordFailure(task, expired, "Worker execution expired");

            return true;
        }

        private void recordFailure(
                TaskEntity task, ClaimedTask claimed, String message) {

            task.setExecutionToken(null);
            task.setExecutionDeadline(null);
            task.setError(message);
            if (task.getAttemptCount() >= task.getMaxAttempts()) {
                task.setStatus(TaskStatus.DEAD_LETTER);
                task.setNextAttemptAt(null);
                tasks.save(task);
                WorkflowEntity workflow = workflows.findById(claimed.workflowId()).orElseThrow();
                workflow.setStatus(WorkflowStatus.FAILED);
                workflows.save(workflow);
                events.record(claimed.workflowId(), claimed.id(), EventType.TASK_DEAD_LETTERED,
                        "Task exhausted retries: " + message);
                events.record(claimed.workflowId(), null, EventType.WORKFLOW_FAILED,
                        "A task entered the dead-letter state");
            } else {
                task.setStatus(TaskStatus.RETRY_WAIT);
                task.setNextAttemptAt(Instant.now().plus(retry.delay(task.getAttemptCount())));
                tasks.save(task);
                events.record(claimed.workflowId(), claimed.id(), EventType.TASK_RETRY_SCHEDULED,
                        "Retry scheduled after attempt " + task.getAttemptCount());
            }
        }
    }

    @Component
    @ConditionalOnProperty(
            prefix = "faultline.scheduler",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    public static class ExecutionRecoveryScheduler {
        private final TaskRepository tasks;
        private final TaskStateService states;
        private final FaultlineProperties properties;

        public ExecutionRecoveryScheduler(
                TaskRepository tasks,
                TaskStateService states,
                FaultlineProperties properties) {
            this.tasks = tasks;
            this.states = states;
            this.properties = properties;
        }

        @Scheduled(fixedDelayString = "${faultline.scheduler.fixed-delay:1s}")
        public void recoverExpiredExecutions() {
            Instant now = Instant.now();

            tasks.findExpiredExecutionIds(
                    now,
                    PageRequest.of(0, properties.scheduler().batchSize()))
                    .forEach(id -> states.recoverExpired(id, now));
        }
    }

    @Service
    public static class TaskExecutionService {
        private final LeaseService leases;
        private final TaskStateService states;
        private final HandlerRegistry handlers;
        private final FaultlineProperties properties;
        private final String workerId = UUID.randomUUID().toString();

        public TaskExecutionService(LeaseService leases, TaskStateService states,
                                    HandlerRegistry handlers, FaultlineProperties properties) {
            this.leases = leases; this.states = states; this.handlers = handlers; this.properties = properties;
        }

        @Async("faultlineTaskExecutor")
        public void execute(UUID taskId) {
            String key = "faultline:task:" + taskId;
            String leaseOwner = workerId + ":" + UUID.randomUUID();
            if (!leases.acquire(key, leaseOwner, properties.lease().duration())) return;
            try {
                Optional<ClaimedTask> claimed = states.claim(taskId);
                if (claimed.isEmpty()) return;
                try {
                    String result = handlers.require(claimed.get().type()).execute(claimed.get().payload());
                    states.complete(claimed.get(), result);
                } catch (Exception ex) {
                    states.fail(claimed.get(), ex);
                }
            } finally {
                leases.release(key, leaseOwner);
            }
        }
    }

    @Component
    @ConditionalOnProperty(prefix = "faultline.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
    public static class WorkflowScheduler {
        private final TaskRepository tasks;
        private final TaskExecutionService execution;
        private final FaultlineProperties properties;
        public WorkflowScheduler(TaskRepository tasks, TaskExecutionService execution, FaultlineProperties properties) {
            this.tasks = tasks; this.execution = execution; this.properties = properties;
        }
        @Scheduled(fixedDelayString = "${faultline.scheduler.fixed-delay:1s}")
        public void dispatch() {
            tasks.findRunnableCandidateIds(Instant.now(), PageRequest.of(0, properties.scheduler().batchSize()))
                    .forEach(execution::execute);
        }
    }
}
