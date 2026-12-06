package com.kl.agent.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 从 step_run 读出的单步追踪记录。
 *
 * @param stepId       计划中的步骤 ID
 * @param seq          计划中的展示/调度顺序
 * @param toolName     工具名
 * @param args         工具参数
 * @param dependsOn    前置步骤 ID 列表
 * @param status       持久化步骤状态
 * @param output       工具输出，失败或跳过时可为空
 * @param errorClass   错误类型，成功时为 null
 * @param errorMessage 错误说明，成功时为 null
 * @param latencyMs    工具调用耗时，单位毫秒
 */
public record StepTrace(
        String stepId,
        int seq,
        String toolName,
        Map<String, Object> args,
        List<String> dependsOn,
        StepRunStatus status,
        Object output,
        String errorClass,
        String errorMessage,
        long latencyMs
) {

    public StepTrace {
        if (stepId == null || stepId.isBlank()) {
            throw new IllegalArgumentException("stepId 不能为空");
        }
        if (toolName == null || toolName.isBlank()) {
            throw new IllegalArgumentException("toolName 不能为空");
        }
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs 不能为负数");
        }
        args = args == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(args));
        dependsOn = dependsOn == null ? List.of() : List.copyOf(dependsOn);
        status = Objects.requireNonNull(status, "status");
    }
}
