package com.kl.agent.engine;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

class StepGraphTest {

    /**
     * 测试1：线性依赖的入度、下游和初始 ready 步骤
     */
    @Test
    void buildsLinearGraph() {
        StepGraph graph = StepGraph.from(plan(
                step("s1"),
                step("s2", "s1"),
                step("s3", "s2")));

        assertThat(graph.size()).isEqualTo(3);
        assertThat(graph.indegree("s1")).isZero();
        assertThat(graph.indegree("s2")).isEqualTo(1);
        assertThat(graph.indegree("s3")).isEqualTo(1);
        assertThat(graph.dependents("s1")).containsExactly("s2");
        assertThat(graph.initialReadyStepIds()).containsExactly("s1");
    }

    /**
     * 测试2：菱形依赖的中间层同时就绪
     */
    @Test
    void buildsDiamondGraph() {
        StepGraph graph = StepGraph.from(plan(
                step("s1"),
                step("s2", "s1"),
                step("s3", "s1"),
                step("s4", "s2", "s3")));

        assertThat(graph.dependents("s1")).containsExactly("s2", "s3");
        assertThat(graph.indegree("s4")).isEqualTo(2);
        assertThat(graph.initialReadyStepIds()).containsExactly("s1");
    }

    /**
     * 测试3：依赖不存在时拒绝构图
     */
    @Test
    void rejectsMissingDependency() {
        assertThatThrownBy(() -> StepGraph.from(plan(step("s1", "missing"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("依赖步骤不存在");
    }

    /**
     * 测试4：环依赖被拒绝
     */
    @Test
    void rejectsCycle() {
        assertThatThrownBy(() -> StepGraph.from(plan(
                step("s1", "s2"),
                step("s2", "s1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("环");
    }

    /**
     * 测试5：重复 step id、自依赖和重复依赖都被拒绝
     */
    @Test
    void rejectsInvalidEdgesAndDuplicateIds() {
        assertThatThrownBy(() -> StepGraph.from(plan(
                step("s1"),
                step("s1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重复");

        assertThatThrownBy(() -> StepGraph.from(plan(step("s1", "s1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("自身");

        assertThatThrownBy(() -> StepGraph.from(plan(
                step("s1"),
                step("s2", "s1", "s1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重复依赖");
    }

    private PlanSpec plan(StepSpec... steps) {
        return new PlanSpec("graph test", List.of(steps));
    }

    private StepSpec step(String id, String... dependencies) {
        return new StepSpec(id, "noop", Map.of(), List.of(dependencies));
    }
}
