package com.kl.agent.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import com.kl.agent.tool.ToolErrorType;

class StepResultTest {

    /**
     * 测试1：成功、失败和跳过三种状态的工厂方法
     */
    @Test
    void createsStatusSpecificResults() {
        StepResult success = StepResult.success("s1", "ok", 12);
        assertThat(success.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(success.success()).isTrue();
        assertThat(success.latencyMs()).isEqualTo(12);

        StepResult failure = StepResult.failure(
                "s2", ToolErrorType.TIMEOUT, "超时", 30);
        assertThat(failure.status()).isEqualTo(StepStatus.FAILED);
        assertThat(failure.success()).isFalse();
        assertThat(failure.errorType()).isEqualTo(ToolErrorType.TIMEOUT);

        StepResult skipped = StepResult.skipped("s3");
        assertThat(skipped.status()).isEqualTo(StepStatus.SKIPPED);
        assertThat(skipped.output()).isNull();
        assertThat(skipped.errorMessage()).isNull();
    }

    /**
     * 测试2：非工具失败可以没有 errorType，例如工具不存在或引用解析失败
     */
    @Test
    void allowsFailureWithoutToolErrorType() {
        StepResult failure = StepResult.failure("s1", "工具不存在: missing", 0);

        assertThat(failure.status()).isEqualTo(StepStatus.FAILED);
        assertThat(failure.errorType()).isNull();
        assertThat(failure.errorMessage()).contains("工具不存在");
    }

    /**
     * 测试3：成功结果不能带错误，跳过结果不能带输出
     */
    @Test
    void rejectsInconsistentResults() {
        assertThatThrownBy(() -> new StepResult(
                "s1", StepStatus.SUCCEEDED, "ok", null, "error", 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("成功");

        assertThatThrownBy(() -> new StepResult(
                "s1", StepStatus.SKIPPED, "output", null, null, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("跳过");
    }
}
