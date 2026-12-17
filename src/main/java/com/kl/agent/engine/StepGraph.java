package com.kl.agent.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * 计划步骤的依赖图。
 *
 * <p>只负责构图：统计入度、建立反向依赖表、计算初始 ready 集合，不执行工具。</p>
 *
 * <p><b>前置条件：</b>传入的 {@link PlanSpec} 必须已通过
 * {@link com.kl.agent.plan.PlanValidator} 校验（步骤 id 唯一、依赖存在且不重复、无环）。
 * 结构校验只在 PlanValidator 一处做，这里不再重复。</p>
 */
public final class StepGraph {

    private final Map<String, StepSpec> steps;
    private final Map<String, Integer> indegrees;// 核心数据：记录每个任务的入度（还有几个前置依赖没完成）
    private final Map<String, List<String>> dependents;// 核心数据：反向依赖表（这个任务完成后，能解锁哪些下游任务）
    private final List<String> initialReadyStepIds; // 初始入度为 0 的节点（即一开始就能跑的任务）

    /**
     * 把传进来的 Map 和 List处理成不可变，线程安全
     */
    private StepGraph(Map<String, StepSpec> steps,
                      Map<String, Integer> indegrees,
                      Map<String, List<String>> dependents,
                      List<String> initialReadyStepIds) {
        this.steps = Collections.unmodifiableMap(new LinkedHashMap<>(steps));
        this.indegrees = Collections.unmodifiableMap(new LinkedHashMap<>(indegrees));

        Map<String, List<String>> dependentCopy = new LinkedHashMap<>();
        dependents.forEach((id, list) -> dependentCopy.put(id, List.copyOf(list)));
        this.dependents = Collections.unmodifiableMap(dependentCopy);
        this.initialReadyStepIds = List.copyOf(initialReadyStepIds);
    }

    /**
     * 从已校验的计划构建依赖图。
     */
    public static StepGraph from(PlanSpec plan) {
        Objects.requireNonNull(plan, "plan");

        // 假设 plan 已通过 PlanValidator：步骤 id 唯一、依赖非空且存在
        Map<String, StepSpec> steps = new LinkedHashMap<>();
        for (StepSpec step : plan.steps()) {
            steps.put(step.id(), step);
        }

        Map<String, Integer> indegrees = new LinkedHashMap<>();
        Map<String, List<String>> dependents = new LinkedHashMap<>();
        for (String id : steps.keySet()) {
            indegrees.put(id, 0);
            dependents.put(id, new ArrayList<>());
        }

        // 统计每个步骤的入度，并建立上游 -> 下游的反向依赖表
        for (StepSpec step : steps.values()) {
            for (String dependency : step.dependsOn()) {
                indegrees.merge(step.id(), 1, Integer::sum);
                dependents.get(dependency).add(step.id());
            }
        }

        List<String> initialReady = initialReadySteps(steps, indegrees);
        return new StepGraph(steps, indegrees, dependents, initialReady);
    }

    /**
     * 初始 ready 步骤按计划声明顺序返回。
     */
    private static List<String> initialReadySteps(Map<String, StepSpec> steps,
                                                  Map<String, Integer> indegrees) {
        List<String> ready = new ArrayList<>();
        for (String id : steps.keySet()) {
            //入度为零则加入记录
            if (indegrees.get(id) == 0) {
                ready.add(id);
            }
        }
        return ready;
    }

    public Optional<StepSpec> find(String stepId) {
        if (stepId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(steps.get(stepId));
    }

    public int size() {
        return steps.size();
    }

    public Set<String> stepIds() {
        return steps.keySet();
    }

    public int indegree(String stepId) {
        return indegrees.getOrDefault(stepId, -1);
    }

    public List<String> dependents(String stepId) {
        return dependents.getOrDefault(stepId, List.of());
    }

    public List<String> initialReadyStepIds() {
        return initialReadyStepIds;
    }
}
