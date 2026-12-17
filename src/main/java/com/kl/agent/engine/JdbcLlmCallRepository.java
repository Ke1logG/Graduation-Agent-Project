package com.kl.agent.engine;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 使用 JdbcClient 持久化 llm_call。
 *
 * <p>request_hash 统一在这里根据 requestText 计算 SHA-256，避免调用方口径不一致。</p>
 */
public final class JdbcLlmCallRepository implements LlmCallRepository {

    private static final String INSERT_CALL = """
            INSERT INTO llm_call
                (run_id, call_seq, purpose, request_hash, request_text, raw_response,
                 model, temperature, seed, prompt_tokens, completion_tokens,
                 cost_cny, latency_ms, status, error_class, error_message)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String SELECT_BY_RUN = """
            SELECT run_id, call_seq, purpose, request_text, raw_response,
                   model, temperature, seed, prompt_tokens, completion_tokens,
                   cost_cny, latency_ms, status, error_class, error_message
            FROM llm_call
            WHERE run_id = ?
            ORDER BY call_seq
            """;

    private final JdbcClient jdbcClient;

    public JdbcLlmCallRepository(JdbcClient jdbcClient) {
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient");
    }

    @Override
    public void insert(LlmCall call) {
        Objects.requireNonNull(call, "call");
        jdbcClient.sql(INSERT_CALL)
                .param(call.runId())
                .param(call.callSeq())
                .param(call.purpose().name())
                .param(sha256Hex(call.requestText()))
                .param(call.requestText())
                .param(call.rawResponse())
                .param(call.model())
                .param(call.temperature())
                .param(call.seed())
                .param(call.promptTokens())
                .param(call.completionTokens())
                .param(call.costCny())
                .param(call.latencyMs())
                .param(call.status())
                .param(call.errorClass())
                .param(call.errorMessage())
                .update();
    }

    @Override
    public List<LlmCall> findByRunId(String runId) {
        if (runId == null || runId.isBlank()) {
            return List.of();
        }
        return jdbcClient.sql(SELECT_BY_RUN)
                .param(runId)
                .query()
                .listOfRows()
                .stream()
                .map(this::toLlmCall)
                .toList();
    }

    private LlmCall toLlmCall(Map<String, Object> row) {
        return new LlmCall(
                text(row.get("run_id")),
                ((Number) row.get("call_seq")).intValue(),
                LlmCallPurpose.valueOf(text(row.get("purpose"))),
                text(row.get("request_text")),
                text(row.get("raw_response")),
                text(row.get("model")),
                decimal(row.get("temperature")),
                row.get("seed") == null
                        ? null
                        : ((Number) row.get("seed")).longValue(),
                nullableInt(row.get("prompt_tokens")),
                nullableInt(row.get("completion_tokens")),
                decimal(row.get("cost_cny")),
                row.get("latency_ms") == null
                        ? 0
                        : ((Number) row.get("latency_ms")).longValue(),
                text(row.get("status")),
                text(row.get("error_class")),
                text(row.get("error_message"))
        );
    }

    /**
     * 计算请求文本的 SHA-256 十六进制摘要。
     */
    static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 不支持 SHA-256", e);
        }
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(value.toString());
    }

    private static Integer nullableInt(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
