package com.kl.agent.tool;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class ToolInvokerTest {

    /**
     * 测试1：正常工具返回输出，并记录非负耗时
     */
    @Test
    void returnsSuccessfulOutputAndLatency() {
        ToolInvoker invoker = new ToolInvoker(Duration.ofSeconds(1));

        ToolResult result = invoker.invoke(new FakeSearchTool(), Map.of("query", "Frieren"));

        assertThat(result.success()).isTrue();
        assertThat(result.errorType()).isNull();
        assertThat(result.errorMessage()).isNull();
        assertThat(result.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(result.output()).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) result.output()).containsKey("items")).isTrue();
    }

    /**
     * 测试2：工具抛异常时返回 EXECUTION_ERROR，不把异常直接抛给调用方
     */
    @Test
    void wrapsToolException() {
        ToolInvoker invoker = new ToolInvoker(Duration.ofSeconds(1));
        Tool failing = tool("fail", args -> {
            throw new IllegalStateException("boom");
        });

        ToolResult result = invoker.invoke(failing, Map.of());

        assertThat(result.success()).isFalse();
        assertThat(result.output()).isNull();
        assertThat(result.errorType()).isEqualTo(ToolErrorType.EXECUTION_ERROR);
        assertThat(result.errorMessage()).contains("fail").contains("boom");
    }

    /**
     * 测试3：超过默认超时返回 TIMEOUT
     */
    @Test
    void returnsTimeoutForDefaultTimeout() {
        ToolInvoker invoker = new ToolInvoker(Duration.ofMillis(30));

        ToolResult result = invoker.invoke(sleepingTool(2_000), Map.of());

        assertThat(result.success()).isFalse();
        assertThat(result.errorType()).isEqualTo(ToolErrorType.TIMEOUT);
        assertThat(result.errorMessage()).contains("slow");
    }

    /**
     * 测试4：单次调用可以覆盖默认超时（工具调用超时时间短于默认超时时间）
     */
    @Test
    void allowsPerCallTimeoutOverride() {
        ToolInvoker invoker = new ToolInvoker(Duration.ofSeconds(2));

        ToolResult result = invoker.invoke(
                sleepingTool(2_000),
                Map.of(),
                Duration.ofMillis(30)
        );

        assertThat(result.success()).isFalse();
        assertThat(result.errorType()).isEqualTo(ToolErrorType.TIMEOUT);
    }

    /**
     * 测试5：非法超时直接拒绝，避免立即超时或无限等待
     */
    @Test
    void rejectsNonPositiveTimeout() {
        assertThatThrownBy(() -> new ToolInvoker(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("defaultTimeout");

        ToolInvoker invoker = new ToolInvoker(Duration.ofSeconds(1));
        assertThatThrownBy(() -> invoker.invoke(
                new FakeSearchTool(),
                Map.of(),
                Duration.ofMillis(-1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("timeout");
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
