package com.kl.agent.web;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/runs/from-goal 的请求体：只提供任务目标，由 LLM 生成计划。
 */
public record CreateGoalRunRequest(
        @NotBlank(message = "goal 不能为空")
        String goal
) {
}
