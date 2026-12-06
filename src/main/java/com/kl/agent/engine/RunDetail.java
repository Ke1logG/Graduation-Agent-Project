package com.kl.agent.engine;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.kl.agent.plan.PlanSpec;

/**
 * 从 workflow_run + step_run 读出的运行详情。
 *
 * @param runId        运行 ID
 * @param traceId      全链路追踪 ID
 * @param prompt       用户原始任务描述
 * @param plannerMode  规划器模式
 * @param status       运行最终状态
 * @param plan         本次运行使用的结构化计划
 * @param finalOutput  最终输出，失败时可为空
 * @param errorMessage 失败说明，成功时为 null
 * @param createdAt    运行创建时间
 * @param finishedAt   运行结束时间，未结束时为 null
 * @param steps        按 seq 排序的步骤追踪记录
 */
public record RunDetail(
        String runId,
        String traceId,
        String prompt,
        String plannerMode,
        RunStatus status,
        PlanSpec plan,
        Object finalOutput,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime finishedAt,
        List<StepTrace> steps
) {

    public RunDetail {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Objects.requireNonNull(status, "status");
        plan = Objects.requireNonNull(plan, "plan");
        steps = List.copyOf(steps);
    }
}
