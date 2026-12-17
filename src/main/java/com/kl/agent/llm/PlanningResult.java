package com.kl.agent.llm;

import java.util.Objects;

import com.kl.agent.plan.PlanSpec;

/**
 * 一次规划的结果：结构化计划 + 模型调用元数据。
 *
 * @param plan     解析得到的结构化计划
 * @param response 原始模型响应（文本、模型名、token 用量）；脚本规划器没有模型调用时为 null
 */
public record PlanningResult(
        PlanSpec plan,
        LlmResponse response
) {

    public PlanningResult {
        Objects.requireNonNull(plan, "plan");
    }
}
