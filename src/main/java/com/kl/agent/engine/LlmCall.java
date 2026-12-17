package com.kl.agent.engine;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 一条 LLM 调用记录；对应 llm_call 表的一行。
 *
 * <p>request_hash 不在这里保存，统一由仓储根据 requestText 计算后落库。</p>
 *
 * @param runId            所属运行 ID
 * @param callSeq          同一 run 内的调用序号，从 1 递增
 * @param purpose          调用用途：PLAN / REPLAN / REPAIR
 * @param requestText      完整请求文本（用于回放与审计）
 * @param rawResponse      模型原始响应；调用失败时可为 null
 * @param model            实际使用的模型名
 * @param temperature      采样温度
 * @param seed             随机种子
 * @param promptTokens     输入 token 数
 * @param completionTokens 输出 token 数
 * @param costCny          估算成本（人民币）；P2-2 成本计量实现前可为 null
 * @param latencyMs        调用耗时（毫秒）
 * @param status           调用结果状态，如 SUCCEEDED / FAILED
 * @param errorClass       失败类型
 * @param errorMessage     失败说明
 */
public record LlmCall(
        String runId,
        int callSeq,
        LlmCallPurpose purpose,
        String requestText,
        String rawResponse,
        String model,
        BigDecimal temperature,
        Long seed,
        Integer promptTokens,
        Integer completionTokens,
        BigDecimal costCny,
        long latencyMs,
        String status,
        String errorClass,
        String errorMessage
) {

    public LlmCall {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (callSeq < 1) {
            throw new IllegalArgumentException("callSeq 必须大于 0");
        }
        Objects.requireNonNull(purpose, "purpose");
        Objects.requireNonNull(requestText, "requestText");
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs 不能为负数");
        }
        if (promptTokens != null && promptTokens < 0) {
            throw new IllegalArgumentException("promptTokens 不能为负数");
        }
        if (completionTokens != null && completionTokens < 0) {
            throw new IllegalArgumentException("completionTokens 不能为负数");
        }
    }
}
