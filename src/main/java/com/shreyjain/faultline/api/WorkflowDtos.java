package com.shreyjain.faultline.api;

import com.shreyjain.faultline.domain.EventType;
import com.shreyjain.faultline.domain.TaskStatus;
import com.shreyjain.faultline.domain.WorkflowStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WorkflowDtos {
    private WorkflowDtos() {}

    public record CreateTaskRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Size(max = 80) String type,
            String payload,
            List<@NotBlank String> dependsOn,
            @Min(1) @Max(10) Integer maxAttempts
    ) {
        public CreateTaskRequest {
            payload = payload == null || payload.isBlank() ? "{}" : payload;
            dependsOn = dependsOn == null ? List.of() : List.copyOf(dependsOn);
            maxAttempts = maxAttempts == null ? 3 : maxAttempts;
        }
    }

    public record CreateWorkflowRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 160) String idempotencyKey,
            @NotEmpty List<@Valid CreateTaskRequest> tasks
    ) {
        public CreateWorkflowRequest {
            tasks = tasks == null ? List.of() : List.copyOf(tasks);
        }
    }

    public record TaskResponse(
            UUID id, String key, String type, TaskStatus status,
            int attemptCount, int maxAttempts, Instant nextAttemptAt,
            String result, String error, List<String> dependsOn
    ) {}

    public record WorkflowResponse(
            UUID id, String name, String idempotencyKey, WorkflowStatus status,
            Instant createdAt, Instant updatedAt, List<TaskResponse> tasks
    ) {}

    public record EventResponse(
            UUID id, UUID workflowId, UUID taskId, EventType type,
            String message, Instant createdAt
    ) {}

    public record ReplayPlanResponse(UUID workflowId, List<String> deterministicTaskOrder) {}

    public record ErrorResponse(
            Instant timestamp, int status, String error,
            String message, Map<String, String> fieldErrors
    ) {}
}
