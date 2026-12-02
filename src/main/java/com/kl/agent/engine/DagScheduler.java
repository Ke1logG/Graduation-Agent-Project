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

    private final StepGraph graph;// 建好的图纸
    private final Map<String, Integer> remainingDependencies;// 动态的剩余依赖数
    private final Deque<String> ready = new ArrayDeque<>();// 就绪队列
    private final Set<String> dispatched = new HashSet<>();// 已派发（正在跑）的步骤
    private final Set<String> completed = new HashSet<>();// 已完成的步骤


    public DagScheduler(StepGraph graph) {
        this.graph = Objects.requireNonNull(graph, "graph");
        this.remainingDependencies = new HashMap<>();
        // 把图纸里的初始入度抄一份过来
        for (String id : graph.stepIds()) {
            remainingDependencies.put(id, graph.indegree(id));
        }
        // 把图纸里找出的初始可跑步骤，放入就绪队列
        ready.addAll(graph.initialReadyStepIds());
    }

    /**
     * 取出一个可执行步骤并标记为已派发；没有 ready 步骤时返回空。
     */
    public Optional<StepSpec> nextReady() {
        // 从队列头部取一个就绪步骤
        String id = ready.pollFirst();
        // 队列空了，说明现在没有可以跑的任务了
        if (id == null) {
            return Optional.empty();
        }
        // 核心防御：如果这个任务已经被派发过了，报错
        if (!dispatched.add(id)) {
            throw new IllegalStateException("步骤被重复派发: " + id);
        }
        //从图纸里取步骤详细信息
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

        //释放下游依赖
        for (String dependent : graph.dependents(stepId)) {
            // 把下游任务的剩余依赖数减 1
            int left = remainingDependencies.merge(dependent, -1, Integer::sum);
            if (left == 0) {
                // 放入就绪队列，等待被 nextReady 取走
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
