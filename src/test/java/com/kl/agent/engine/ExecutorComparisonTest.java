package com.kl.agent.engine;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.plan.PlanParser;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.FakeSearchTool;
import com.kl.agent.tool.FakeWriterTool;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;

/**
 * 顺序执行器与并行执行器的对比验收。
 */
class ExecutorComparisonTest {

    /**
     * 测试1：同一条两步计划，两个执行器的步骤顺序和输出一致
     */
    @Test
    void producesSameOrderAndOutputsAsSequentialExecutor() {
        PlanSpec plan = new PlanParser(new ObjectMapper()).parse(read("valid/two-step.json"));

        FakeWriterTool sequentialWriter = new FakeWriterTool();
        ExecutionResult sequential = new SequentialExecutor(
                new ToolRegistry(new FakeSearchTool(), sequentialWriter))
                .execute(plan);

        FakeWriterTool parallelWriter = new FakeWriterTool();
        ExecutionResult parallel = new ParallelExecutor(
                new StepRunner(
                        new ToolRegistry(new FakeSearchTool(), parallelWriter),
                        new ToolInvoker(Duration.ofSeconds(5))),
                2)
                .execute(plan);

        assertThat(sequential.success()).isTrue();
        assertThat(parallel.success()).isTrue();
        assertThat(parallel.steps())
                .extracting(StepResult::stepId)
                .containsExactlyElementsOf(sequential.steps().stream()
                        .map(StepResult::stepId)
                        .toList());
        assertThat(parallel.steps())
                .extracting(StepResult::status)
                .containsOnly(StepStatus.SUCCEEDED);
        assertThat(parallel.outputs()).isEqualTo(sequential.outputs());
        assertThat(parallelWriter.lastArgs().get("content")).isInstanceOf(List.class);
    }

    /**
     * 测试2：两个独立慢步骤，并行耗时明显小于顺序耗时
     */
    @Test
    void parallelIsFasterThanSequentialForIndependentBranches() {
        PlanSpec plan = new PlanSpec("two slow branches", List.of(
                new StepSpec("s1", "left", Map.of(), List.of()),
                new StepSpec("s2", "right", Map.of(), List.of())
        ));

        Tool left = sleepingTool("left", 250);
        Tool right = sleepingTool("right", 250);

        long sequentialStart = System.nanoTime();
        ExecutionResult sequential = new SequentialExecutor(
                new ToolRegistry(left, right)).execute(plan);
        long sequentialMs = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - sequentialStart);

        long parallelStart = System.nanoTime();
        ExecutionResult parallel = new ParallelExecutor(
                new StepRunner(
                        new ToolRegistry(left, right),
                        new ToolInvoker(Duration.ofSeconds(5))),
                2)
                .execute(plan);
        long parallelMs = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - parallelStart);

        assertThat(sequential.success()).isTrue();
        assertThat(parallel.success()).isTrue();
        System.out.printf(
                "Executor comparison: sequential=%dms parallel=%dms%n",
                sequentialMs, parallelMs);

        // 宽松阈值：只验证并行确实生效，不把它当精确性能基准
        assertThat(parallelMs)
                .as("parallel=%dms sequential=%dms", parallelMs, sequentialMs)
                .isLessThan(sequentialMs - 100);
    }

    private Tool sleepingTool(String name, long millis) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Object execute(Map<String, Object> args) {
                try {
                    Thread.sleep(millis);
                    return name;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("interrupted", e);
                }
            }
        };
    }

    private String read(String fixture) {
        String path = "/plans/" + fixture;
        try (InputStream in = getClass().getResourceAsStream(path)) {
            assertThat(in).as("resource: %s", path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read " + path, e);
        }
    }
}
