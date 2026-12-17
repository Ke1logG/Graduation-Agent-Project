package com.kl.agent.engine;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * llm_call 持久化的真实 MySQL 集成测试。
 *
 * <pre>
 * mvn -Dtest=JdbcLlmCallRepositoryIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class JdbcLlmCallRepositoryIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private LlmCallRepository llmCallRepository;

    /**
     * 测试1：写入成功/失败两条调用，按 call_seq 查回，字段完整且 request_hash 为请求的 SHA-256
     */
    @Test
    void persistsAndReadsCallsInSequence() {
        String runId = UUID.randomUUID().toString();
        try {
            insertParentRun(runId);

            LlmCall success = new LlmCall(
                    runId, 1, LlmCallPurpose.PLAN,
                    "system + user prompt", "{\"goal\":\"x\"}",
                    "qwen3.8-flash",
                    new BigDecimal("0.00"), 42L,
                    660, 524,
                    new BigDecimal("0.012345"),
                    1234L, "SUCCEEDED", null, null);
            LlmCall failure = new LlmCall(
                    runId, 2, LlmCallPurpose.REPAIR,
                    "repair prompt", null,
                    "qwen3.8-flash",
                    new BigDecimal("0.00"), null,
                    null, null,
                    null,
                    50L, "FAILED", "LLM_CLIENT_ERROR", "timeout");

            llmCallRepository.insert(success);
            llmCallRepository.insert(failure);

            List<LlmCall> calls = llmCallRepository.findByRunId(runId);

            assertThat(calls).hasSize(2);
            assertThat(calls)
                    .extracting(LlmCall::callSeq)
                    .containsExactly(1, 2);

            LlmCall loadedSuccess = calls.get(0);
            assertThat(loadedSuccess.purpose()).isEqualTo(LlmCallPurpose.PLAN);
            assertThat(loadedSuccess.requestText()).isEqualTo("system + user prompt");
            assertThat(loadedSuccess.rawResponse()).isEqualTo("{\"goal\":\"x\"}");
            assertThat(loadedSuccess.model()).isEqualTo("qwen3.8-flash");
            assertThat(loadedSuccess.temperature()).isEqualByComparingTo("0.00");
            assertThat(loadedSuccess.seed()).isEqualTo(42L);
            assertThat(loadedSuccess.promptTokens()).isEqualTo(660);
            assertThat(loadedSuccess.completionTokens()).isEqualTo(524);
            assertThat(loadedSuccess.costCny()).isEqualByComparingTo("0.012345");
            assertThat(loadedSuccess.latencyMs()).isEqualTo(1234L);
            assertThat(loadedSuccess.status()).isEqualTo("SUCCEEDED");
            assertThat(loadedSuccess.errorClass()).isNull();
            assertThat(loadedSuccess.errorMessage()).isNull();

            LlmCall loadedFailure = calls.get(1);
            assertThat(loadedFailure.purpose()).isEqualTo(LlmCallPurpose.REPAIR);
            assertThat(loadedFailure.rawResponse()).isNull();
            assertThat(loadedFailure.seed()).isNull();
            assertThat(loadedFailure.promptTokens()).isNull();
            assertThat(loadedFailure.completionTokens()).isNull();
            assertThat(loadedFailure.costCny()).isNull();
            assertThat(loadedFailure.latencyMs()).isEqualTo(50L);
            assertThat(loadedFailure.status()).isEqualTo("FAILED");
            assertThat(loadedFailure.errorClass()).isEqualTo("LLM_CLIENT_ERROR");
            assertThat(loadedFailure.errorMessage()).isEqualTo("timeout");

            // request_hash 由仓储计算，必须是请求文本的 SHA-256 十六进制
            String hash = jdbcClient.sql(
                            "SELECT request_hash FROM llm_call WHERE run_id = ? AND call_seq = 1")
                    .param(runId)
                    .query(String.class)
                    .single();
            assertThat(hash)
                    .hasSize(64)
                    .isEqualTo(sha256Hex("system + user prompt"));

            assertThat(llmCallRepository.findByRunId("missing-run")).isEmpty();
        } finally {
            deleteParentRun(runId);
        }
    }

    /**
     * 测试2：同一 run 内 call_seq 重复时被唯一约束拒绝
     */
    @Test
    void rejectsDuplicateCallSequence() {
        String runId = UUID.randomUUID().toString();
        try {
            insertParentRun(runId);

            LlmCall call = new LlmCall(
                    runId, 1, LlmCallPurpose.PLAN,
                    "prompt", "{}", "fake-model",
                    null, null, 1, 1, null,
                    10L, "SUCCEEDED", null, null);
            llmCallRepository.insert(call);

            assertThatThrownBy(() -> llmCallRepository.insert(call))
                    .isInstanceOf(DataIntegrityViolationException.class);

            assertThat(llmCallRepository.findByRunId(runId)).hasSize(1);
        } finally {
            deleteParentRun(runId);
        }
    }

    private void insertParentRun(String runId) {
        jdbcClient.sql("""
                        INSERT INTO workflow_run
                            (run_id, trace_id, prompt, planner_mode, status)
                        VALUES (?, ?, ?, 'LLM', 'PLANNING')
                        """)
                .param(runId)
                .param(UUID.randomUUID().toString())
                .param("llm call repo test")
                .update();
    }

    /** 删除 workflow_run 会级联删除 llm_call */
    private void deleteParentRun(String runId) {
        jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                .param(runId)
                .update();
    }

    private static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
