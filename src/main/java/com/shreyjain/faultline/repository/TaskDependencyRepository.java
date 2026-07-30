package com.shreyjain.faultline.repository;

import com.shreyjain.faultline.domain.TaskDependencyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.UUID;

public interface TaskDependencyRepository extends JpaRepository<TaskDependencyEntity, UUID> {
    @Query("""
            select count(d) from TaskDependencyEntity d
            where d.task.id = :taskId
              and d.dependsOnTask.status <> com.shreyjain.faultline.domain.TaskStatus.COMPLETED
            """)
    long countIncompleteDependencies(@Param("taskId") UUID taskId);

    @Query("""
            select d from TaskDependencyEntity d
            join fetch d.task join fetch d.dependsOnTask
            where d.task.workflow.id = :workflowId
            """)
    List<TaskDependencyEntity> findAllForWorkflow(@Param("workflowId") UUID workflowId);
}
