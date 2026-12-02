package com.kl.agent.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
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
 * <p>只保存拓扑关系和入度，不执行工具。构造时拒绝缺失依赖、重复依赖、
 * 自依赖、重复 step id 和环，保证后续调度器拿到的是合法 DAG。</p>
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
     * 从计划构建依赖图；非法图直接抛 IllegalArgumentException。
     */
    public static StepGraph from(PlanSpec plan) {
        //判空校验
        Objects.requireNonNull(plan, "plan");
        if (plan.steps() == null) {
            throw new IllegalArgumentException("steps 不能为空");
        }

        //把步骤转成哈希映射表（跟之前检验的处理一样）
        Map<String, StepSpec> steps = collectSteps(plan.steps());
        //初始化空的入度表（全填 0）和依赖表（全填空列表）
        Map<String, Integer> indegrees = new LinkedHashMap<>();
        Map<String, List<String>> dependents = new LinkedHashMap<>();
        //遍历初始化
        for (String id : steps.keySet()) {
            indegrees.put(id, 0);
            dependents.put(id, new ArrayList<>());
        }

        //遍历步骤，记录步骤影响的下游步骤，完善入度
        for (StepSpec step : steps.values()) {
            addDependencies(step, steps, indegrees, dependents);
        }

        //入度为0加入“准备好”表
        List<String> initialReady = initialReadySteps(steps, indegrees);
        //判断有无环依赖
        validateAcyclic(steps, indegrees, dependents);

        return new StepGraph(steps, indegrees, dependents, initialReady);
    }

    /**
     * 把步骤转成哈希映射表（跟之前检验的处理一样）
     */
    private static Map<String, StepSpec> collectSteps(List<StepSpec> planSteps) {
        Map<String, StepSpec> steps = new LinkedHashMap<>();
        for (StepSpec step : planSteps) {
            if (step == null) {
                throw new IllegalArgumentException("存在空步骤");
            }
            if (isBlank(step.id())) {
                throw new IllegalArgumentException("步骤 id 不能为空");
            }
            if (steps.putIfAbsent(step.id(), step) != null) {
                throw new IllegalArgumentException("步骤 id 重复: " + step.id());
            }
        }
        return steps;
    }

    private static void addDependencies(StepSpec step,
                                        Map<String, StepSpec> steps,
                                        Map<String, Integer> indegrees,
                                        Map<String, List<String>> dependents) {
        if (step.dependsOn() == null) {
            throw new IllegalArgumentException("dependsOn 不能为空: " + step.id());
        }

        //依赖校验部分
        Set<String> seen = new HashSet<>();
        for (String dependency : step.dependsOn()) {
            if (isBlank(dependency)) {
                throw new IllegalArgumentException("依赖 id 不能为空: " + step.id());
            }
            // 比如 dependsOn 写了两次 "s1"
            if (!seen.add(dependency)) {
                throw new IllegalArgumentException(
                        "重复依赖: " + step.id() + " -> " + dependency);
            }
            // 自己不能依赖自己
            if (dependency.equals(step.id())) {
                throw new IllegalArgumentException("步骤不能依赖自身: " + step.id());
            }
            // 依赖的任务必须存在
            if (!steps.containsKey(dependency)) {
                throw new IllegalArgumentException(
                        "依赖步骤不存在: " + step.id() + " -> " + dependency);
            }

            //只要找到一个前置依赖，就把步骤的入度加 1
            indegrees.merge(step.id(), 1, Integer::sum);
            //建立下游关注表，方便上游依赖执行完后找到对应可能影响的下游操作
            dependents.get(dependency).add(step.id());
        }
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

    /**
     * 用 Kahn 遍历做环检测；入度未归零的节点说明存在环。
     */
    private static void validateAcyclic(Map<String, StepSpec> steps,
                                        Map<String, Integer> indegrees,
                                        Map<String, List<String>> dependents) {
        //创建入度副本
        Map<String, Integer> remaining = new HashMap<>(indegrees);
        //重新算入入度为0的节点
        Deque<String> ready = new ArrayDeque<>();
        for (String id : steps.keySet()) {
            if (remaining.get(id) == 0) {
                ready.add(id);
            }
        }

        int visited = 0;
        // 剥掉第一个节点
        while (!ready.isEmpty()) {
            String id = ready.removeFirst();
            //记录剥掉的节点数
            visited++;
            //把依赖它的下游节点的入度减 1，如果减到 0 就入队
            for (String dependent : dependents.get(id)) {
                int left = remaining.merge(dependent, -1, Integer::sum);
                if (left == 0) {
                    ready.addLast(dependent);
                }
            }
        }
        //如果剥掉的节点数 < 总节点数，说明存在环（互相依赖，谁都不肯先死）
        if (visited != steps.size()) {
            throw new IllegalArgumentException("依赖图存在环");
        }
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
