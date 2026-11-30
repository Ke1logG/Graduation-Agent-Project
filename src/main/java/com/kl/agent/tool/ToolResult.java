package com.kl.agent.tool;

/**
 * 一次工具调用的统一结果。
 *
 * @param success      是否成功
 * @param output       工具输出；失败时为 null
 * @param errorType    失败类型；成功时为 null
 * @param errorMessage 失败说明；成功时为 null
 * @param latencyMs    调用耗时，单位毫秒
 */
public record ToolResult(
        boolean success,
        Object output,
        ToolErrorType errorType,
        String errorMessage,
        long latencyMs
) {

    public ToolResult {
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs 不能为负数");
        }
        if (success && (errorType != null || errorMessage != null)) {
            throw new IllegalArgumentException("成功结果不能带错误信息");
        }
        if (!success && errorType == null) {
            throw new IllegalArgumentException("失败结果必须带 errorType");
        }
    }

    public static ToolResult success(Object output, long latencyMs) {
        return new ToolResult(true, output, null, null, latencyMs);
    }

    public static ToolResult failure(ToolErrorType errorType, String errorMessage, long latencyMs) {
        return new ToolResult(false, null, errorType, errorMessage, latencyMs);
    }
}
