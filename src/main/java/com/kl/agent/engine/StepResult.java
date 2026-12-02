package com.kl.agent.engine;

import java.util.Objects;

import com.kl.agent.tool.ToolErrorType;

/**
 * 单个步骤的执行结果。
 *
 * @param stepId       步骤 id
 * @param status       执行状态
 * @param output       工具输出；失败或跳过时为 null
 * @param errorType    工具错误类型；非工具错误或成功时为 null
 * @param errorMessage 失败说明；成功或跳过时为 null
 * @param latencyMs    工具调用耗时，单位毫秒
 */
public record StepResult(
        String stepId,
        StepStatus status,
        Object output,
        ToolErrorType errorType,
        String errorMessage,
        long latencyMs
) {

    public StepResult {
        if (stepId == null || stepId.isBlank()) {
            throw new IllegalArgumentException("stepId 不能为空");
        }
        status = Objects.requireNonNull(status, "status");
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs 不能为负数");
        }
        if (status == StepStatus.SUCCEEDED
                && (errorType != null || errorMessage != null)) {
            throw new IllegalArgumentException("成功结果不能带错误信息");
        }
        if (status == StepStatus.FAILED && errorMessage == null) {
            throw new IllegalArgumentException("失败结果必须带 errorMessage");
        }
        if (status == StepStatus.SKIPPED
                && (output != null || errorType != null || errorMessage != null)) {
            throw new IllegalArgumentException("跳过结果不能带输出或错误");
        }
    }

    /**
     * 保留便捷判断，调用方不需要直接比较 StepStatus。
     */
    public boolean success() {
        return status == StepStatus.SUCCEEDED;
    }

    public static StepResult success(String stepId, Object output, long latencyMs) {
        return new StepResult(stepId, StepStatus.SUCCEEDED, output, null, null, latencyMs);
    }

    public static StepResult success(String stepId, Object output) {
        return success(stepId, output, 0);
    }

    public static StepResult failure(String stepId,
                                     ToolErrorType errorType,
                                     String errorMessage,
                                     long latencyMs) {
        return new StepResult(stepId, StepStatus.FAILED, null, errorType, errorMessage, latencyMs);
    }

    /**
     * 非工具错误，例如工具不存在或引用解析失败。
     */
    public static StepResult failure(String stepId, String errorMessage, long latencyMs) {
        return failure(stepId, null, errorMessage, latencyMs);
    }

    public static StepResult failure(String stepId, String errorMessage) {
        return failure(stepId, errorMessage, 0);
    }

    public static StepResult skipped(String stepId) {
        return new StepResult(stepId, StepStatus.SKIPPED, null, null, null, 0);
    }
}
