package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.CreateTaskRequest;
import com.shreyjain.faultline.error.ApiErrors.BadRequest;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;

class DagValidatorTest {
    private final DagValidator validator = new DagValidator();

    @Test void acceptsDagAndReturnsStableOrder() {
        validator.validate(List.of(task("build"), task("test", "build"), task("deploy", "test")));
        assertThat(validator.stableTopologicalOrder(
                List.of("deploy", "build", "test"),
                Map.of("build", List.of(), "test", List.of("build"), "deploy", List.of("test"))))
                .containsExactly("build", "test", "deploy");
    }

    @Test void rejectsCycle() {
        assertThatThrownBy(() -> validator.validate(List.of(task("a", "b"), task("b", "a"))))
                .isInstanceOf(BadRequest.class).hasMessageContaining("cycle");
    }

    private CreateTaskRequest task(String key, String... parents) {
        return new CreateTaskRequest(key, "NOOP", "{}", List.of(parents), 3);
    }


    @Test
    void rejectsMissingDependencies() {
        List<CreateTaskRequest> tasks = List.of(
                task("build"),
                task("deploy", "missing-task")
        );

        assertThatThrownBy(() -> validator.validate(tasks))
                .isInstanceOf(BadRequest.class)
                .hasMessageContaining("missing task");
    }


    @Test
    void rejectsDuplicateTaskKeys() {
        List<CreateTaskRequest> tasks = List.of(
                task("build"),
                task("build")
        );

        assertThatThrownBy(() -> validator.validate(tasks))
                .isInstanceOf(BadRequest.class)
                .hasMessageContaining("Duplicate");
    }


    @Test
    void rejectsDuplicateDependencies() {
        assertThatThrownBy(() -> validator.validate(List.of(
                task("build"),
                task("deploy", "build", "build")
        )))
                .isInstanceOf(BadRequest.class)
                .hasMessageContaining("Duplicate dependency");
    }

}
