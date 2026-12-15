package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.CreateTaskRequest;
import com.shreyjain.faultline.api.WorkflowDtos.CreateWorkflowRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class WorkflowServiceIntegrationTest {
    @Autowired WorkflowService workflows;

    @Test void submissionIsIdempotentAndReplayOrderIsStable() {
        CreateWorkflowRequest request = new CreateWorkflowRequest("release", "release-001", List.of(
                task("build"), task("test", "build"), task("deploy", "test")));
        var first = workflows.create(request);
        var second = workflows.create(request);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(workflows.replayPlan(first.id()).deterministicTaskOrder())
                .containsExactly("build", "test", "deploy");
    }

    private CreateTaskRequest task(String key, String... parents) {
        return new CreateTaskRequest(key, "NOOP", "{}", List.of(parents), 3);
    }

    @Autowired
    com.shreyjain.faultline.repository.TaskRepository taskRepository;

    @Autowired
    com.shreyjain.faultline.execution.ExecutionEngine.TaskStateService states;

    @Test
    void schedulerDispatchesOnlyReadyTasks() {
        var workflow = workflows.create(new CreateWorkflowRequest(
                "scheduler-test", "scheduler-readiness-001",
                List.of(task("build"), task("test", "build"))));

        workflows.start(workflow.id());

        var buildId = workflow.tasks().stream()
                .filter(t -> t.key().equals("build"))
                .findFirst().orElseThrow().id();

        var testId = workflow.tasks().stream()
                .filter(t -> t.key().equals("test"))
                .findFirst().orElseThrow().id();

        var candidates = taskRepository.findRunnableCandidateIds(
                java.time.Instant.now(),
                org.springframework.data.domain.PageRequest.of(0, 100));

        assertThat(candidates).contains(buildId).doesNotContain(testId);

        var claimed = states.claim(buildId).orElseThrow();
        states.complete(claimed, "{}");

        candidates = taskRepository.findRunnableCandidateIds(
                java.time.Instant.now(),
                org.springframework.data.domain.PageRequest.of(0, 100));

        assertThat(candidates).contains(testId).doesNotContain(buildId);
    }


    private com.shreyjain.faultline.api.WorkflowDtos.WorkflowResponse
    createSingleTaskWorkflow() {
        return workflows.create(new CreateWorkflowRequest(
                "safety-test",
                java.util.UUID.randomUUID().toString(),
                List.of(task("build"))));
    }

    @Test
    void cannotClaimTaskBeforeWorkflowStarts() {
        var workflow = createSingleTaskWorkflow();

        assertThat(states.claim(workflow.tasks().getFirst().id()))
                .isEmpty();
    }

    @Test
    void repeatedStartIsIdempotent() {
        var workflow = createSingleTaskWorkflow();

        workflows.start(workflow.id());
        var second = workflows.start(workflow.id());

        assertThat(second.status())
                .isEqualTo(
                    com.shreyjain.faultline.domain.WorkflowStatus.RUNNING);
    }

    @Test
    void cannotReplayRunningWorkflow() {
        var workflow = createSingleTaskWorkflow();
        workflows.start(workflow.id());

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> workflows.replay(workflow.id()))
                .isInstanceOf(
                    com.shreyjain.faultline.error.ApiErrors.BadRequest.class);
    }

    @Test
    void taskCannotBeClaimedTwice() {
        var workflow = createSingleTaskWorkflow();
        workflows.start(workflow.id());

        var taskId = workflow.tasks().getFirst().id();

        assertThat(states.claim(taskId)).isPresent();
        assertThat(states.claim(taskId)).isEmpty();
    }

    @Test
    void staleCompletionCannotOverwriteCompletedResult() {
        var workflow = createSingleTaskWorkflow();
        workflows.start(workflow.id());

        var claimed = states.claim(
                workflow.tasks().getFirst().id()).orElseThrow();

        states.complete(claimed, "original-result");
        states.complete(claimed, "stale-result");

        assertThat(workflows.get(workflow.id())
                .tasks().getFirst().result())
                .isEqualTo("original-result");
    }

}
