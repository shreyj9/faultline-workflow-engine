package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.EventResponse;
import com.shreyjain.faultline.domain.EventType;
import com.shreyjain.faultline.domain.WorkflowEventEntity;
import com.shreyjain.faultline.repository.WorkflowEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class EventService {
    private final WorkflowEventRepository repository;
    public EventService(WorkflowEventRepository repository) { this.repository = repository; }

    @Transactional
    public void record(UUID workflowId, UUID taskId, EventType type, String message) {
        WorkflowEventEntity event = new WorkflowEventEntity();
        event.setWorkflowId(workflowId);
        event.setTaskId(taskId);
        event.setEventType(type);
        event.setMessage(message);
        repository.save(event);
    }

    @Transactional(readOnly = true)
    public List<EventResponse> list(UUID workflowId) {
        return repository.findByWorkflowIdOrderByCreatedAtAsc(workflowId).stream()
                .map(e -> new EventResponse(e.getId(), e.getWorkflowId(), e.getTaskId(),
                        e.getEventType(), e.getMessage(), e.getCreatedAt()))
                .toList();
    }
}
