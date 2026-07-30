package com.shreyjain.faultline.repository;
import com.shreyjain.faultline.domain.WorkflowEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface WorkflowEventRepository extends JpaRepository<WorkflowEventEntity, UUID> {
    List<WorkflowEventEntity> findByWorkflowIdOrderByCreatedAtAsc(UUID workflowId);
}
