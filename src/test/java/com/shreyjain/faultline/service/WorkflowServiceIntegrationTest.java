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

}
