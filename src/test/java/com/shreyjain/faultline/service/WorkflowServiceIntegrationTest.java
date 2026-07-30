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
}
