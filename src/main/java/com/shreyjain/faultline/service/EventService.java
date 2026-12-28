package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.EventResponse;
import com.shreyjain.faultline.domain.EventType;
import com.shreyjain.faultline.domain.WorkflowEventEntity;
import com.shreyjain.faultline.repository.WorkflowEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.EnumMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

@Service
public class EventService {
    private final WorkflowEventRepository repository;

    private final Map<EventType, Counter> eventCounters =
            new EnumMap<>(EventType.class);

    public EventService(
            WorkflowEventRepository repository,
            MeterRegistry registry) {
        this.repository = repository;

        for (EventType type : EventType.values()) {
            eventCounters.put(type, Counter.builder("faultline.events")
                    .description("Committed workflow and task events")
                    .tag("event", type.name())
                    .register(registry));
        }
    }

    @Transactional
    public void record(UUID workflowId, UUID taskId, EventType type, String message) {
        WorkflowEventEntity event = new WorkflowEventEntity();
        event.setWorkflowId(workflowId);
        event.setTaskId(taskId);
        event.setEventType(type);
        event.setMessage(message);
        repository.save(event);

        Counter counter = eventCounters.get(type);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            counter.increment();
                        }
                    });
        } else {
            counter.increment();
        }
    }

    @Transactional(readOnly = true)
    public List<EventResponse> list(UUID workflowId) {
        return repository.findByWorkflowIdOrderByCreatedAtAsc(workflowId).stream()
                .map(e -> new EventResponse(e.getId(), e.getWorkflowId(), e.getTaskId(),
                        e.getEventType(), e.getMessage(), e.getCreatedAt()))
                .toList();
    }
}
