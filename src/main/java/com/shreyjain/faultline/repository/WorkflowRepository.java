package com.shreyjain.faultline.repository;
import com.shreyjain.faultline.domain.WorkflowEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface WorkflowRepository extends JpaRepository<WorkflowEntity, UUID> {
    Optional<WorkflowEntity> findByIdempotencyKey(String key);
}
