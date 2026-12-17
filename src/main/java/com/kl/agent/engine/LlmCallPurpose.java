package com.kl.agent.engine;

/**
 * llm_call.purpose 的取值。
 */
public enum LlmCallPurpose {
    // 首次生成计划
    PLAN,
    // 校验失败后让模型重新规划
    REPLAN,
    // 对解析失败/畸形输出做轻量修复
    REPAIR
}
