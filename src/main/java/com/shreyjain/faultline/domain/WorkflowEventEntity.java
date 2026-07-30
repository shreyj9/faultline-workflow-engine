package com.shreyjain.faultline.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workflow_events")
public class WorkflowEventEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "workflow_id", nullable = false)
    private UUID workflowId;
    @Column(name = "task_id")
    private UUID taskId;
    @Enumerated(EnumType.STRING) @Column(name = "event_type", nullable = false, length = 48)
    private EventType eventType;
    @Column(nullable = false, length = 1000)
    private String message;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist void onCreate() { createdAt = Instant.now(); }
    public UUID getId() { return id; }
    public UUID getWorkflowId() { return workflowId; }
    public void setWorkflowId(UUID id) { this.workflowId = id; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID id) { this.taskId = id; }
    public EventType getEventType() { return eventType; }
    public void setEventType(EventType type) { this.eventType = type; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public Instant getCreatedAt() { return createdAt; }
}
