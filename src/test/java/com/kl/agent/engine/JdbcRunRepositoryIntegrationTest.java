package com.kl.agent.engine;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.ToolErrorType;

/**
 * workflow_run / step_run 的真实 MySQL 集成测试。
 *
 * <pre>
 * mvn -Dtest=JdbcRunRepositoryIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class JdbcRunRepositoryIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void persistsAndReadsRunAndSteps() {
        String runId = UUID.randomUUID().toString();
        String traceId = UUID.randomUUID().toString();
        PlanSpec plan = new PlanSpec("test run", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren"), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/test.json", "content", "$s1.items"),
                        List.of("s1"))
        ));
        JdbcRunRepository repository = new JdbcRunRepository(jdbcClient, objectMapper);

        try {
            repository.createRun(new RunStart(
                    runId, traceId, "test goal", "SCRIPTED",
                    RunStatus.EXECUTING, plan));
            repository.insertPlanSteps(runId, plan);

            RunDetail pending = repository.findRun(runId).orElseThrow();
            assertThat(pending.traceId()).isEqualTo(traceId);
            assertThat(pending.status()).isEqualTo(RunStatus.EXECUTING);
            assertThat(pending.steps()).hasSize(2);
            assertThat(pending.steps())
                    .extracting(StepTrace::status)
                    .containsOnly(StepRunStatus.PENDING);
            assertThat(pending.steps().get(0).args()).containsEntry("query", "Frieren");
            assertThat(pending.steps().get(1).dependsOn()).containsExactly("s1");

            repository.updateStepResult(runId, StepResult.success(
                    "s1", Map.of("items", List.of("Frieren")), 12));
            repository.updateStepResult(runId, StepResult.failure(
                    "s2", ToolErrorType.EXECUTION_ERROR, "boom", 30));
            repository.finishRun(runId, RunStatus.FAILED,
                    Map.of("partial", true), "boom");

            RunDetail finished = repository.findRun(runId).orElseThrow();
            assertThat(finished.status()).isEqualTo(RunStatus.FAILED);
            assertThat(finished.finalOutput()).isInstanceOf(Map.class);
            assertThat(finished.errorMessage()).isEqualTo("boom");
            assertThat(finished.createdAt()).isNotNull();
            assertThat(finished.finishedAt()).isNotNull();
            assertThat(finished.plan().goal()).isEqualTo("test run");

            assertThat(finished.steps())
                    .extracting(StepTrace::status)
                    .containsExactly(
                            StepRunStatus.SUCCEEDED,
                            StepRunStatus.FAILED_FINAL);
            assertThat(finished.steps().get(0).output()).isInstanceOf(Map.class);
            assertThat(finished.steps().get(0).latencyMs()).isEqualTo(12);
            assertThat(finished.steps().get(1).errorClass())
                    .isEqualTo(ToolErrorType.EXECUTION_ERROR.name());
            assertThat(finished.steps().get(1).latencyMs()).isEqualTo(30);
        } finally {
            jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                    .param(runId)
                    .update();
        }
    }

    @Test
    void returnsEmptyForUnknownRun() {
        JdbcRunRepository repository = new JdbcRunRepository(jdbcClient, objectMapper);

        Optional<RunDetail> result = repository.findRun(UUID.randomUUID().toString());

        assertThat(result).isEmpty();
    }
}
