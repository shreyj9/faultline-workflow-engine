package com.shreyjain.faultline.service;

import com.shreyjain.faultline.api.WorkflowDtos.CreateTaskRequest;
import com.shreyjain.faultline.error.ApiErrors.BadRequest;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DagValidator {
    public void validate(List<CreateTaskRequest> tasks) {
        Map<String, CreateTaskRequest> byKey = new LinkedHashMap<>();
        for (CreateTaskRequest task : tasks) {
            if (byKey.putIfAbsent(task.key(), task) != null) {
                throw new BadRequest("Duplicate task key: " + task.key());
            }
        }
        for (CreateTaskRequest task : tasks) {
            Set<String> seenDependencies = new HashSet<>();
            for (String dependency : task.dependsOn()) {
                if (!seenDependencies.add(dependency)) {
                    throw new BadRequest(
                            "Duplicate dependency for task '"
                            + task.key() + "': " + dependency);
                }
                if (!byKey.containsKey(dependency)) {
                    throw new BadRequest("Task '" + task.key() + "' depends on missing task '" + dependency + "'");
                }
                if (task.key().equals(dependency)) {
                    throw new BadRequest("Task cannot depend on itself: " + task.key());
                }
            }
        }
        Map<String, Integer> state = new HashMap<>();
        for (String key : byKey.keySet()) visit(key, byKey, state, new ArrayDeque<>());
    }

    public List<String> stableTopologicalOrder(
            Collection<String> keys, Map<String, List<String>> dependencies) {
        Map<String, Integer> indegree = new HashMap<>();
        Map<String, List<String>> outgoing = new HashMap<>();
        keys.forEach(key -> { indegree.put(key, 0); outgoing.put(key, new ArrayList<>()); });
        dependencies.forEach((task, deps) -> {
            indegree.put(task, deps.size());
            deps.forEach(dep -> outgoing.computeIfAbsent(dep, ignored -> new ArrayList<>()).add(task));
        });
        PriorityQueue<String> ready = new PriorityQueue<>();
        indegree.forEach((key, degree) -> { if (degree == 0) ready.add(key); });
        List<String> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            String current = ready.poll();
            order.add(current);
            List<String> children = outgoing.getOrDefault(current, List.of());
            children.sort(String::compareTo);
            for (String child : children) {
                int next = indegree.computeIfPresent(child, (ignored, value) -> value - 1);
                if (next == 0) ready.add(child);
            }
        }
        if (order.size() != keys.size()) throw new BadRequest("Workflow graph contains a cycle");
        return List.copyOf(order);
    }

    private void visit(String key, Map<String, CreateTaskRequest> tasks,
                       Map<String, Integer> state, Deque<String> path) {
        if (state.getOrDefault(key, 0) == 1) {
            path.addLast(key);
            throw new BadRequest("Workflow graph contains a cycle: " + String.join(" -> ", path));
        }
        if (state.getOrDefault(key, 0) == 2) return;
        state.put(key, 1);
        path.addLast(key);
        for (String dependency : tasks.get(key).dependsOn()) visit(dependency, tasks, state, path);
        path.removeLast();
        state.put(key, 2);
    }
}
