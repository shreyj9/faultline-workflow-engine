package com.shreyjain.faultline.api;

import com.shreyjain.faultline.api.WorkflowDtos.*;
import com.shreyjain.faultline.service.EventService;
import com.shreyjain.faultline.service.WorkflowService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class WorkflowController {
    private final WorkflowService workflows;
    private final EventService events;
    public WorkflowController(WorkflowService workflows, EventService events) {
        this.workflows = workflows; this.events = events;
    }

    @GetMapping("/")
    public Map<String, Object> index() {
        return Map.of("service", "faultline-workflow-engine", "status", "ok",
                "timestamp", Instant.now().toString(), "swagger", "/swagger-ui.html");
    }

    @PostMapping("/api/v1/workflows")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an idempotent DAG workflow")
    public WorkflowResponse create(@Valid @RequestBody CreateWorkflowRequest request) {
        return workflows.create(request);
    }

    @GetMapping("/api/v1/workflows/{id}")
    public WorkflowResponse get(@PathVariable UUID id) { return workflows.get(id); }

    @PostMapping("/api/v1/workflows/{id}/start")
    public WorkflowResponse start(@PathVariable UUID id) { return workflows.start(id); }

    @GetMapping("/api/v1/workflows/{id}/events")
    public List<EventResponse> events(@PathVariable UUID id) {
        workflows.get(id);
        return events.list(id);
    }

    @GetMapping("/api/v1/workflows/{id}/replay-plan")
    public ReplayPlanResponse replayPlan(@PathVariable UUID id) { return workflows.replayPlan(id); }

    @PostMapping("/api/v1/workflows/{id}/replay")
    public WorkflowResponse replay(@PathVariable UUID id) { return workflows.replay(id); }

    @PostMapping("/api/v1/workflows/{id}/resume")
    @Operation(summary = "Resume a failed workflow while preserving completed tasks")
    public WorkflowResponse resume(@PathVariable UUID id) {
        return workflows.resume(id);
    }

}
