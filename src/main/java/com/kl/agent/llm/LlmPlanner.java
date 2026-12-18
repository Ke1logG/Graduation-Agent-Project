package com.kl.agent.llm;

import java.util.Objects;

import com.kl.agent.plan.PlanParser;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.tool.ToolCatalog;

/**
 * 真实 LLM 规划器：把任务目标转换为结构化计划。
 *
 * <p>只负责提示词调用和 L0 解析；计划校验、修复重规划、工具执行都不在这里。</p>
 */
public final class LlmPlanner implements Planner {

    private final LlmClient llmClient;
    private final PlanParser planParser;
    private final String systemPrompt;

    public LlmPlanner(LlmClient llmClient, PlanParser planParser, ToolCatalog toolCatalog) {
        this(llmClient, planParser, new PlanPromptBuilder(toolCatalog).systemPrompt());
    }

    /**
     * 允许测试或后续场景替换系统提示词。
     */
    LlmPlanner(LlmClient llmClient, PlanParser planParser, String systemPrompt) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
        this.planParser = Objects.requireNonNull(planParser, "planParser");
        this.systemPrompt = Objects.requireNonNull(systemPrompt, "systemPrompt");
    }

    /**
     * 调一次模型，把返回文本交给 PlanParser，并保留原始响应和 token 用量。
     *
     * <p>解析失败原样抛出 PlanParseException，由上层决定是否做一次修复重规划。</p>
     */
    @Override
    public PlanningResult plan(String goal) {
        if (goal == null || goal.isBlank()) {
            throw new IllegalArgumentException("goal 不能为空");
        }

        //调用模型并解析成功后，把 LlmResponse 一并放进 PlanningResult 返回，不再丢弃原始响应和 token 元数据。
        LlmResponse response = llmClient.complete(systemPrompt, goal);
        PlanSpec plan = planParser.parse(response.text());
        return new PlanningResult(plan, response, requestText(systemPrompt, goal));
    }

    /**
     * 把 system 提示词和用户目标拼成确定性请求文本，用于 llm_call 的 request_text/request_hash。
     */
    private static String requestText(String systemPrompt, String goal) {
        return "system:\n" + systemPrompt + "\n\nuser:\n" + goal;
    }
}
