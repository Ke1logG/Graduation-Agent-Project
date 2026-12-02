package com.kl.agent.engine;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;

class ParallelExecutorTest {

    /**
     * 测试1：菱形 DAG 全部成功，结果按计划顺序返回
     */
    @Test
    void executesDiamondGraphAndPreservesPlanOrder() {
        AtomicInteger executions = new AtomicInteger();
        ParallelExecutor executor = executor(2,
                countingTool("a", executions),
                countingTool("b", executions),
                countingTool("c", executions),
                countingTool("d", executions));

        ExecutionResult result = executor.execute(plan(
                step("s1", "a"),
                step("s2", "b", "s1"),
                step("s3", "c", "s1"),
                step("s4", "d", "s2", "s3")));

        assertThat(result.success()).isTrue();
        assertThat(result.steps())
                .extracting(StepResult::stepId)
                .containsExactly("s1", "s2", "s3", "s4");
        assertThat(result.steps())
                .extracting(StepResult::status)
                .containsOnly(StepStatus.SUCCEEDED);
        assertThat(result.outputs()).containsKeys("s1", "s2", "s3", "s4");
        assertThat(executions).hasValue(4);
    }

    /**
     * 测试2：两个无依赖步骤必须能同时启动，否则会互相等待到超时
     */
    @Test
    void runsIndependentBranchesConcurrently() {
        CountDownLatch started = new CountDownLatch(2);
        ParallelExecutor executor = executor(2,
                barrierTool("left", started),
                barrierTool("right", started));

        ExecutionResult result = executor.execute(plan(
                step("s1", "left"),
                step("s2", "right")));

        assertThat(result.success()).isTrue();
        assertThat(result.steps()).hasSize(2);
    }

    /**
     * 测试3：步骤失败后，未开始的下游步骤标记为 SKIPPED
     */
    @Test
    void skipsUnstartedStepsAfterFailure() {
        ParallelExecutor executor = executor(2,
                failingTool("fail"),
                tool("ok", args -> "ok"));

        ExecutionResult result = executor.execute(plan(
                step("s1", "fail"),
                step("s2", "ok", "s1"),
                step("s3", "ok", "s2")));

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).contains("boom");
        assertThat(result.steps())
                .extracting(StepResult::stepId)
                .containsExactly("s1", "s2", "s3");
        assertThat(result.steps())
                .extracting(StepResult::status)
                .containsExactly(StepStatus.FAILED, StepStatus.SKIPPED, StepStatus.SKIPPED);
        assertThat(result.outputs()).isEmpty();
    }

    /**
     * 测试4：失败发生后等待已在执行的步骤结束，但其下游不再启动
     */
    @Test
    void waitsForInFlightStepsAfterFailure() {
        ParallelExecutor executor = executor(2,
                sleepingTool("slow", 200),
                failingTool("fail"),
                tool("ok", args -> "ok"));

        ExecutionResult result = executor.execute(plan(
                step("s1", "slow"),
                step("s2", "fail"),
                step("s3", "ok", "s1")));

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).contains("boom");
        assertThat(result.steps())
                .extracting(StepResult::status)
                .containsExactly(StepStatus.SUCCEEDED, StepStatus.FAILED, StepStatus.SKIPPED);
        assertThat(result.outputs()).containsKey("s1");
    }

    /**
     * 测试5：完成顺序与计划顺序不同，最终结果仍按计划顺序排列
     */
    @Test
    void ordersResultsByPlanNotCompletion() {
        ParallelExecutor executor = executor(2,
                sleepingTool("slow", 200),
                sleepingTool("fast", 10));

        ExecutionResult result = executor.execute(plan(
                step("s1", "slow"),
                step("s2", "fast")));

        assertThat(result.success()).isTrue();
        assertThat(result.steps())
                .extracting(StepResult::stepId)
                .containsExactly("s1", "s2");
    }

    /**
     * 测试6：每个步骤只执行一次
     */
    @Test
    void executesEachStepOnlyOnce() {
        AtomicInteger executions = new AtomicInteger();
        ParallelExecutor executor = executor(2, countingTool("once", executions));

        ExecutionResult result = executor.execute(plan(step("s1", "once")));

        assertThat(result.success()).isTrue();
        assertThat(executions).hasValue(1);
    }

    /**
     * 测试7：图非法或计划为空时直接返回失败，不启动执行
     */
    @Test
    void rejectsInvalidOrEmptyPlan() {
        ParallelExecutor executor = executor(2, tool("ok", args -> "ok"));

        ExecutionResult empty = executor.execute(new PlanSpec("empty", List.of()));
        assertThat(empty.success()).isFalse();
        assertThat(empty.errorMessage()).contains("没有步骤");

        ExecutionResult invalid = executor.execute(plan(step("s1", "ok", "missing")));
        assertThat(invalid.success()).isFalse();
        assertThat(invalid.errorMessage()).contains("依赖步骤不存在");
        assertThat(invalid.steps()).isEmpty();
    }

    private ParallelExecutor executor(int parallelism, Tool... tools) {
        StepRunner runner = new StepRunner(
                new ToolRegistry(tools),
                new ToolInvoker(Duration.ofSeconds(5)));
        return new ParallelExecutor(runner, parallelism);
    }

    private PlanSpec plan(StepSpec... steps) {
        return new PlanSpec("parallel test", List.of(steps));
    }

    private StepSpec step(String id, String tool, String... dependencies) {
        return new StepSpec(id, tool, Map.of(), List.of(dependencies));
    }

    private Tool countingTool(String name, AtomicInteger executions) {
        return tool(name, args -> {
            executions.incrementAndGet();
            return name;
        });
    }

    private Tool barrierTool(String name, CountDownLatch started) {
        return tool(name, args -> {
            started.countDown();
            try {
                if (!started.await(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("branches did not start together");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            }
            return name;
        });
    }

    private Tool sleepingTool(String name, long millis) {
        return tool(name, args -> {
            try {
                Thread.sleep(millis);
                return name;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            }
        });
    }

    private Tool failingTool(String name) {
        return tool(name, args -> {
            throw new IllegalStateException("boom");
        });
    }

    private Tool tool(String name, ToolBody body) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Object execute(Map<String, Object> args) {
                return body.execute(args);
            }
        };
    }

    @FunctionalInterface
    private interface ToolBody {
        Object execute(Map<String, Object> args);
    }
}
