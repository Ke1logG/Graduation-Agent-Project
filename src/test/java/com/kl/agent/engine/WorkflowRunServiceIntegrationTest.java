package com.kl.agent.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.kl.agent.llm.LlmResponse;
import com.kl.agent.llm.Planner;
import com.kl.agent.llm.PlanningResult;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.PlanValidator;
import com.kl.agent.plan.StepSpec;

/**
 * WorkflowRunService 的真实 MySQL 集成测试。
 *
 * <pre>
 * mvn -Dtest=WorkflowRunServiceIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class WorkflowRunServiceIntegrationTest {

    private static final Path OUTPUT = Path.of("runs/p1-4b-test.json");

    @Autowired
    private WorkflowRunService service;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private RunRepository runRepository;

    @Autowired
    private LlmCallRepository llmCallRepository;

    @Autowired
    private PlanValidator planValidator;

    @Autowired
    private ParallelExecutor parallelExecutor;

    @Test
    void executesAndPersistsRun() throws Exception {
        PlanSpec plan = new PlanSpec("service integration", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren", "limit", 2), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/p1-4b-test.json", "content", "$s1.items"),
                        List.of("s1"))
        ));

        RunDetail detail = service.execute("find Frieren and write", plan);

        try {
            assertThat(detail.status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(detail.steps()).hasSize(2);
            assertThat(detail.steps())
                    .extracting(StepTrace::status)
                    .containsOnly(StepRunStatus.SUCCEEDED);
            assertThat(detail.createdAt()).isNotNull();
            assertThat(detail.finishedAt()).isNotNull();
            assertThat(detail.finalOutput()).isInstanceOf(Map.class);
            assertThat(Files.exists(OUTPUT)).isTrue();
        } finally {
            Files.deleteIfExists(OUTPUT);
            jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                    .param(detail.runId())
                    .update();
        }
    }

    /**
     * 测试2：由 goal 规划执行时，真实 MySQL 同时写入 workflow_run、step_run 和 llm_call
     */
    @Test
    void plansFromGoalAndPersistsLlmCall() {
        PlanSpec plan = new PlanSpec("llm goal integration", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "2 + 3"), List.of())));
        LlmResponse response = new LlmResponse(
                "{\"goal\":\"llm goal integration\",\"steps\":[]}",
                "qwen3.8-flash", 120, 30);
        Planner planner = goal -> new PlanningResult(
                plan, response, "system:\nS\n\nuser:\n" + goal);
        WorkflowRunService llmService = new WorkflowRunService(
                runRepository, planValidator, parallelExecutor,
                planner, llmCallRepository);

        RunDetail detail = llmService.executeFromGoal("calculate 2 + 3");

        try {
            assertThat(detail.status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(detail.plan()).isNotNull();
            assertThat(detail.steps())
                    .extracting(StepTrace::status)
                    .containsExactly(StepRunStatus.SUCCEEDED);

            List<LlmCall> calls = llmCallRepository.findByRunId(detail.runId());
            assertThat(calls).hasSize(1);
            LlmCall call = calls.get(0);
            assertThat(call.callSeq()).isEqualTo(1);
            assertThat(call.purpose()).isEqualTo(LlmCallPurpose.PLAN);
            assertThat(call.status()).isEqualTo("SUCCEEDED");
            assertThat(call.model()).isEqualTo("qwen3.8-flash");
            assertThat(call.promptTokens()).isEqualTo(120);
            assertThat(call.completionTokens()).isEqualTo(30);
            assertThat(call.requestText()).contains("calculate 2 + 3");
        } finally {
            jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                    .param(detail.runId())
                    .update();
        }
    }
}
