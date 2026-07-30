package com.shreyjain.faultline.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "task_dependencies", uniqueConstraints = @UniqueConstraint(
        name = "uk_task_dependency", columnNames = {"task_id", "depends_on_task_id"}))
public class TaskDependencyEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private TaskEntity task;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "depends_on_task_id", nullable = false)
    private TaskEntity dependsOnTask;

    public TaskEntity getTask() { return task; }
    public void setTask(TaskEntity task) { this.task = task; }
    public TaskEntity getDependsOnTask() { return dependsOnTask; }
    public void setDependsOnTask(TaskEntity task) { this.dependsOnTask = task; }
}
