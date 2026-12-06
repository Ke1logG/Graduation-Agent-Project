package com.kl.agent.engine;

import java.util.Objects;

import com.kl.agent.plan.PlanSpec;

/**
 * 创建一条运行记录所需的初始信息。
 *
 * @param runId       运行 ID
 * @param traceId     全链路追踪 ID
 * @param prompt      用户原始任务描述
 * @param plannerMode 规划器模式，如 SCRIPTED / LLM
 * @param status      初始运行状态
 * @param plan        校验通过的结构化计划
 */
public record RunStart(
        String runId,
        String traceId,
        String prompt,
        String plannerMode,
        RunStatus status,
        PlanSpec plan
) {

    public RunStart {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (traceId == null || traceId.isBlank()) {
            throw new IllegalArgumentException("traceId 不能为空");
        }
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("prompt 不能为空");
        }
        if (plannerMode == null || plannerMode.isBlank()) {
            throw new IllegalArgumentException("plannerMode 不能为空");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(plan, "plan");
    }
}
