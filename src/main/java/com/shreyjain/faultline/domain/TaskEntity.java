package com.shreyjain.faultline.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workflow_tasks", uniqueConstraints = @UniqueConstraint(
        name = "uk_workflow_task_key", columnNames = {"workflow_id", "task_key"}))
public class TaskEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_id", nullable = false)
    private WorkflowEntity workflow;
    @Column(name = "task_key", nullable = false, length = 120)
    private String taskKey;
    @Column(name = "task_type", nullable = false, length = 80)
    private String taskType;
    @Lob @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String payload = "{}";
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 32)
    private TaskStatus status = TaskStatus.PENDING;
    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 3;
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;
    @Lob @Column(columnDefinition = "LONGTEXT")
    private String result;
    @Lob @Column(columnDefinition = "LONGTEXT")
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "execution_token", length = 36)
    private String executionToken;

    @Column(name = "execution_deadline")
    private Instant executionDeadline;

    @Version
    private long version;

    @PrePersist void onCreate() { createdAt = updatedAt = Instant.now(); }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public WorkflowEntity getWorkflow() { return workflow; }
    public void setWorkflow(WorkflowEntity workflow) { this.workflow = workflow; }
    public String getTaskKey() { return taskKey; }
    public void setTaskKey(String taskKey) { this.taskKey = taskKey; }
    public String getTaskType() { return taskType; }
    public void setTaskType(String taskType) { this.taskType = taskType; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public TaskStatus getStatus() { return status; }
    public void setStatus(TaskStatus status) { this.status = status; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(Instant nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Instant getCreatedAt() { return createdAt; }

    public String getExecutionToken() {
        return executionToken;
    }

    public void setExecutionToken(String token) {
        this.executionToken = token;
    }

    public Instant getExecutionDeadline() {
        return executionDeadline;
    }

    public void setExecutionDeadline(Instant deadline) {
        this.executionDeadline = deadline;
    }
}
