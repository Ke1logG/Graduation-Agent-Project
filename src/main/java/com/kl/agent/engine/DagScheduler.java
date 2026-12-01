package com.kl.agent.engine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.kl.agent.plan.StepSpec;

/**
 * 纯调度状态机：维护 ready 队列、未完成入度和已完成步骤。
 *
 * <p>只决定“下一步可以跑谁”，不执行工具、不开线程、不做失败处理。
 * 并行执行器需要保证同一时刻只有一个线程调用本类。</p>
 */
public final class DagScheduler {

    private final StepGraph graph;
    private final Map<String, Integer> remainingDependencies;
    private final Deque<String> ready = new ArrayDeque<>();
    private final Set<String> dispatched = new HashSet<>();
    private final Set<String> completed = new HashSet<>();

    public DagScheduler(StepGraph graph) {
        this.graph = Objects.requireNonNull(graph, "graph");
        this.remainingDependencies = new HashMap<>();
        for (String id : graph.stepIds()) {
            remainingDependencies.put(id, graph.indegree(id));
        }
        ready.addAll(graph.initialReadyStepIds());
    }

    /**
     * 取出一个可执行步骤并标记为已派发；没有 ready 步骤时返回空。
     */
    public Optional<StepSpec> nextReady() {
        String id = ready.pollFirst();
        if (id == null) {
            return Optional.empty();
        }
        if (!dispatched.add(id)) {
            throw new IllegalStateException("步骤被重复派发: " + id);
        }
        return graph.find(id);
    }

    /**
     * 标记步骤完成，并释放入度归零的下游步骤。
     */
    public void complete(String stepId) {
        if (stepId == null || !dispatched.contains(stepId)) {
            throw new IllegalArgumentException("步骤尚未派发: " + stepId);
        }
        if (!completed.add(stepId)) {
            throw new IllegalStateException("步骤被重复完成: " + stepId);
        }

        for (String dependent : graph.dependents(stepId)) {
            int left = remainingDependencies.merge(dependent, -1, Integer::sum);
            if (left == 0) {
                ready.addLast(dependent);
            }
        }
    }

    /**
     * 还有 ready 或未完成步骤时为 true；已派发但未完成的步骤也算未完成。
     */
    public boolean hasRemaining() {
        return !ready.isEmpty() || completed.size() < graph.size();
    }

    public boolean isComplete() {
        return completed.size() == graph.size();
    }

    public int readyCount() {
        return ready.size();
    }

    public int completedCount() {
        return completed.size();
    }

    public int remainingDependencies(String stepId) {
        return remainingDependencies.getOrDefault(stepId, -1);
    }
}
