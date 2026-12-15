package com.shreyjain.faultline.repository;

import com.shreyjain.faultline.domain.TaskEntity;
import com.shreyjain.faultline.domain.TaskStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TaskRepository extends JpaRepository<TaskEntity, UUID> {
    @EntityGraph(attributePaths = "workflow")
    List<TaskEntity> findByWorkflowIdOrderByTaskKeyAsc(UUID workflowId);

    long countByWorkflowIdAndStatusNot(UUID workflowId, TaskStatus status);

    @Query("""
            select t.id from TaskEntity t
            where t.workflow.status = com.shreyjain.faultline.domain.WorkflowStatus.RUNNING
              and (t.status = com.shreyjain.faultline.domain.TaskStatus.PENDING
                   or (t.status = com.shreyjain.faultline.domain.TaskStatus.RETRY_WAIT
                       and t.nextAttemptAt <= :now))
              and not exists (
                  select d.id from TaskDependencyEntity d
                  where d.task.id = t.id
                    and d.dependsOnTask.status <>
                        com.shreyjain.faultline.domain.TaskStatus.COMPLETED
              )
            order by t.createdAt asc, t.id asc
            """)
    List<UUID> findRunnableCandidateIds(@Param("now") Instant now, Pageable pageable);

    @Query("select t.workflow.id from TaskEntity t where t.id = :id")
    java.util.Optional<UUID> findWorkflowIdForTask(
            @Param("id") UUID id);

    @Query("""
            select t.id from TaskEntity t
            where t.status =
                com.shreyjain.faultline.domain.TaskStatus.RUNNING
              and (t.executionDeadline is null
                   or t.executionDeadline <= :now)
            order by t.createdAt asc, t.id asc
            """)
    List<UUID> findExpiredExecutionIds(
            @Param("now") Instant now, Pageable pageable);
}
