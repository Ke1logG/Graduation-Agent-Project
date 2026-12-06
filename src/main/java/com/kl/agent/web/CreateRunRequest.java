package com.kl.agent.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.kl.agent.plan.PlanSpec;

/**
 * POST /api/runs 的请求体；P1 要求直接带结构化计划。
 */
public record CreateRunRequest(
        @NotBlank(message = "goal 不能为空")
        String goal,
        @NotNull(message = "plan 不能为空")
        PlanSpec plan
) {
}
