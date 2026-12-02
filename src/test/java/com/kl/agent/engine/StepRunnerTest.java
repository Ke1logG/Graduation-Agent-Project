package com.kl.agent.engine;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.FakeSearchTool;
import com.kl.agent.tool.FakeWriterTool;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolErrorType;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;

class StepRunnerTest {

    /**
     * 测试1：正常工具返回 SUCCEEDED、输出和耗时
     */
    @Test
    void runsToolSuccessfully() {
        StepRunner runner = runner(new FakeSearchTool());

        StepResult result = runner.run(step("s1", "search_anime", Map.of("query", "Frieren")), Map.of());

        assertThat(result.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(result.success()).isTrue();
        assertThat(result.errorType()).isNull();
        assertThat(result.errorMessage()).isNull();
        assertThat(result.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(result.output()).isInstanceOf(Map.class);
    }

    /**
     * 测试2：工具不存在时返回 FAILED，错误类型为 null
     */
    @Test
    void failsWhenToolIsMissing() {
        StepRunner runner = new StepRunner(
                new ToolRegistry(),
                new ToolInvoker(Duration.ofSeconds(1)));

        StepResult result = runner.run(step("s1", "missing", Map.of()), Map.of());

        assertThat(result.status()).isEqualTo(StepStatus.FAILED);
        assertThat(result.errorType()).isNull();
        assertThat(result.errorMessage()).contains("工具不存在");
        assertThat(result.latencyMs()).isZero();
    }

    /**
     * 测试3：工具异常由 ToolInvoker 包装成 EXECUTION_ERROR
     */
    @Test
    void wrapsToolException() {
        Tool failing = tool("fail", args -> {
            throw new IllegalStateException("boom");
        });
        StepRunner runner = runner(failing);

        StepResult result = runner.run(step("s1", "fail", Map.of()), Map.of());

        assertThat(result.status()).isEqualTo(StepStatus.FAILED);
        assertThat(result.errorType()).isEqualTo(ToolErrorType.EXECUTION_ERROR);
        assertThat(result.errorMessage()).contains("boom");
    }

    /**
     * 测试4：工具超时返回 TIMEOUT
     */
    @Test
    void returnsTimeoutFailure() {
        StepRunner runner = new StepRunner(
                new ToolRegistry(sleepingTool(2_000)),
                new ToolInvoker(Duration.ofMillis(30)));

        StepResult result = runner.run(step("s1", "slow", Map.of()), Map.of());

        assertThat(result.status()).isEqualTo(StepStatus.FAILED);
        assertThat(result.errorType()).isEqualTo(ToolErrorType.TIMEOUT);
        assertThat(result.errorMessage()).contains("超时");
    }

    /**
     * 测试5：调用前解析 $sN 引用，并传给工具
     */
    @Test
    void resolvesReferencesBeforeInvokingTool() {
        FakeWriterTool writer = new FakeWriterTool();
        StepRunner runner = runner(writer);
        StepSpec step = step("s2", "writer",
                Map.of("path", "runs/out.json", "content", "$s1.items"));

        StepResult result = runner.run(step, Map.of("s1", Map.of("items", List.of("a"))));

        assertThat(result.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(writer.lastArgs().get("content")).isInstanceOf(List.class);
        List<?> content = (List<?>) writer.lastArgs().get("content");
        assertThat(content).hasSize(1);
        assertThat(content.get(0)).isEqualTo("a");
    }

    private StepRunner runner(Tool... tools) {
        return new StepRunner(
                new ToolRegistry(tools),
                new ToolInvoker(Duration.ofSeconds(1)));
    }

    private StepSpec step(String id, String tool, Map<String, Object> args) {
        return new StepSpec(id, tool, args, List.of());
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

    private Tool sleepingTool(long millis) {
        return tool("slow", args -> {
            try {
                Thread.sleep(millis);
                return "done";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            }
        });
    }

    @FunctionalInterface
    private interface ToolBody {
        Object execute(Map<String, Object> args);
    }
}
