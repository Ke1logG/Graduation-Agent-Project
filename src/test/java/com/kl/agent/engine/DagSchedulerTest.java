package com.kl.agent.engine;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

class DagSchedulerTest {

    /**
     * 测试1：线性图一次只释放一个步骤
     */
    @Test
    void releasesLinearStepsOneByOne() {
        DagScheduler scheduler = new DagScheduler(StepGraph.from(plan(
                step("s1"),
                step("s2", "s1"),
                step("s3", "s2"))));

        assertThat(nextId(scheduler)).isEqualTo("s1");
        assertThat(scheduler.nextReady()).isEmpty();
        assertThat(scheduler.hasRemaining()).isTrue();

        scheduler.complete("s1");
        assertThat(nextId(scheduler)).isEqualTo("s2");

        scheduler.complete("s2");
        assertThat(nextId(scheduler)).isEqualTo("s3");

        scheduler.complete("s3");
        assertThat(scheduler.hasRemaining()).isFalse();
        assertThat(scheduler.isComplete()).isTrue();
    }

    /**
     * 测试2：菱形图的中间分支同时 ready，汇合步骤等两个分支都完成
     */
    @Test
    void releasesDiamondBranchesTogether() {
        DagScheduler scheduler = new DagScheduler(StepGraph.from(plan(
                step("s1"),
                step("s2", "s1"),
                step("s3", "s1"),
                step("s4", "s2", "s3"))));

        assertThat(nextId(scheduler)).isEqualTo("s1");
        scheduler.complete("s1");

        assertThat(scheduler.readyCount()).isEqualTo(2);
        assertThat(nextId(scheduler)).isEqualTo("s2");
        assertThat(nextId(scheduler)).isEqualTo("s3");

        scheduler.complete("s2");
        assertThat(scheduler.nextReady()).isEmpty();
        assertThat(scheduler.remainingDependencies("s4")).isEqualTo(1);

        scheduler.complete("s3");
        assertThat(nextId(scheduler)).isEqualTo("s4");

        scheduler.complete("s4");
        assertThat(scheduler.isComplete()).isTrue();
    }

    /**
     * 测试3：两个无依赖步骤初始就绪，按计划顺序派发
     */
    @Test
    void dispatchesIndependentStepsInPlanOrder() {
        DagScheduler scheduler = new DagScheduler(StepGraph.from(plan(
                step("s1"),
                step("s2"))));

        assertThat(nextId(scheduler)).isEqualTo("s1");
        assertThat(nextId(scheduler)).isEqualTo("s2");
        assertThat(scheduler.nextReady()).isEmpty();

        scheduler.complete("s1");
        scheduler.complete("s2");
        assertThat(scheduler.isComplete()).isTrue();
    }

    /**
     * 测试4：已派发但未完成的步骤仍然算“还有剩余”
     */
    @Test
    void inFlightStepStillCountsAsRemaining() {
        DagScheduler scheduler = new DagScheduler(StepGraph.from(plan(step("s1"))));

        assertThat(nextId(scheduler)).isEqualTo("s1");
        assertThat(scheduler.hasRemaining()).isTrue();
        assertThat(scheduler.isComplete()).isFalse();
        assertThat(scheduler.readyCount()).isZero();

        scheduler.complete("s1");
        assertThat(scheduler.hasRemaining()).isFalse();
    }

    /**
     * 测试5：未派发或重复完成都被拒绝
     */
    @Test
    void rejectsInvalidCompletion() {
        DagScheduler scheduler = new DagScheduler(StepGraph.from(plan(step("s1"))));

        assertThatThrownBy(() -> scheduler.complete("s1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("尚未派发");

        scheduler.nextReady();
        scheduler.complete("s1");
        assertThatThrownBy(() -> scheduler.complete("s1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("重复完成");
    }

    private String nextId(DagScheduler scheduler) {
        return scheduler.nextReady().orElseThrow().id();
    }

    private PlanSpec plan(StepSpec... steps) {
        return new PlanSpec("scheduler test", List.of(steps));
    }

    private StepSpec step(String id, String... dependencies) {
        return new StepSpec(id, "noop", Map.of(), List.of(dependencies));
    }
}
