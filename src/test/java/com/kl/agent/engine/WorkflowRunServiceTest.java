package com.kl.agent.engine;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import com.kl.agent.llm.LlmClientException;
import com.kl.agent.llm.LlmResponse;
import com.kl.agent.llm.Planner;
import com.kl.agent.llm.PlanningResult;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.PlanValidator;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.DefaultToolCatalog;
import com.kl.agent.tool.FakeSearchTool;
import com.kl.agent.tool.FakeWriterTool;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;
import com.kl.agent.tool.basic.CalculatorTool;

class WorkflowRunServiceTest {

    /**
     * 测试1：成功计划会创建 run、执行步骤并写回结果
     */
    @Test
    void executesAndPersistsSuccessfulRun() {
        TestContext context = context(new FakeSearchTool(), new FakeWriterTool());
        PlanSpec plan = new PlanSpec("successful run", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren"), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/out.json", "content", "$s1.items"),
                        List.of("s1"))
        ));

        RunDetail detail = context.service().execute("find Frieren", plan);

        assertThat(detail.status()).isEqualTo(RunStatus.SUCCEEDED);
        assertThat(detail.steps())
                .extracting(StepTrace::status)
                .containsOnly(StepRunStatus.SUCCEEDED);
        assertThat(detail.finalOutput()).isInstanceOf(Map.class);
        assertThat(context.repository().start().prompt()).isEqualTo("find Frieren");
        assertThat(context.repository().results()).containsKeys("s1", "s2");
    }

    /**
     * 测试2：工具失败时 run 失败，下游步骤标为 SKIPPED
     */
    @Test
    void persistsFailedRunAndSkippedDownstreamSteps() {
        TestContext context = context(new CalculatorTool(), new FakeWriterTool());
        PlanSpec plan = new PlanSpec("failed run", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 / 0"), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/out.json", "content", "never"),
                        List.of("s1"))
        ));

        RunDetail detail = context.service().execute("calculate", plan);

        assertThat(detail.status()).isEqualTo(RunStatus.FAILED);
        assertThat(detail.errorMessage()).contains("除数");
        assertThat(detail.steps())
                .extracting(StepTrace::status)
                .containsExactly(StepRunStatus.FAILED_FINAL, StepRunStatus.SKIPPED);
        assertThat(context.repository().results().get("s2").status())
                .isEqualTo(StepStatus.SKIPPED);
    }

    /**
     * 测试3：计划不合法时不创建 run
     */
    @Test
    void rejectsInvalidPlanBeforeCreatingRun() {
        TestContext context = context(new FakeSearchTool());
        PlanSpec plan = new PlanSpec("invalid", List.of(
                new StepSpec("s1", "missing", Map.of(), List.of())));

        assertThatThrownBy(() -> context.service().execute("invalid", plan))
                .isInstanceOf(InvalidPlanException.class)
                .hasMessageContaining("未注册的工具");

        assertThat(context.repository().start()).isNull();
    }

    /**
     * 测试4：空 prompt 直接拒绝
     */
    @Test
    void rejectsBlankPrompt() {
        TestContext context = context(new FakeSearchTool());
        PlanSpec plan = new PlanSpec("empty prompt", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren"), List.of())));

        assertThatThrownBy(() -> context.service().execute(" ", plan))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prompt");
    }

    /**
     * 测试5：重复依赖在校验层被拒绝，不创建 run（与 StepGraph 规则对齐）
     */
    @Test
    void rejectsDuplicateDependenciesBeforeCreatingRun() {
        TestContext context = context(new CalculatorTool());
        PlanSpec plan = new PlanSpec("duplicate deps", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 + 1"), List.of()),
                new StepSpec("s2", "calculator",
                        Map.of("expression", "2 + 2"), List.of("s1", "s1"))));

        assertThatThrownBy(() -> context.service().execute("duplicate", plan))
                .isInstanceOf(InvalidPlanException.class)
                .hasMessageContaining("重复依赖");

        assertThat(context.repository().start()).isNull();
    }

    /**
     * 测试6：落库意外异常时 run 收口为 FAILED，未写入结果的步骤标为 SKIPPED
     */
    @Test
    void finalizesRunWhenStepPersistenceUnexpectedlyFails() {
        InMemoryRunRepository delegate = new InMemoryRunRepository();
        RunRepository failingOnce = new RunRepository() {
            private boolean thrown = false;

            @Override
            public void createRun(RunStart run) {
                delegate.createRun(run);
            }

            @Override
            public void markExecuting(String runId, PlanSpec plan) {
                delegate.markExecuting(runId, plan);
            }

            @Override
            public void insertPlanSteps(String runId, PlanSpec plan) {
                delegate.insertPlanSteps(runId, plan);
            }

            @Override
            public void updateStepResult(String runId, StepResult result) {
                if (!thrown) {
                    thrown = true;
                    throw new IllegalStateException("模拟写入失败");
                }
                delegate.updateStepResult(runId, result);
            }

            @Override
            public void finishRun(String runId, RunStatus status,
                                  Object finalOutput, String errorMessage) {
                delegate.finishRun(runId, status, finalOutput, errorMessage);
            }

            @Override
            public Optional<RunDetail> findRun(String runId) {
                return delegate.findRun(runId);
            }
        };

        WorkflowRunService service = service(
                failingOnce, new InMemoryLlmCallRepository(), unusedPlanner(),
                new CalculatorTool());
        PlanSpec plan = new PlanSpec("persist failure", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 + 1"), List.of()),
                new StepSpec("s2", "calculator",
                        Map.of("expression", "2 + 2"), List.of("s1"))));

        RunDetail detail = service.execute("persist failure", plan);

        assertThat(detail.status()).isEqualTo(RunStatus.FAILED);
        assertThat(detail.errorMessage()).contains("模拟写入失败");
        assertThat(detail.steps())
                .extracting(StepTrace::status)
                .containsOnly(StepRunStatus.SKIPPED);
    }

    /**
     * 测试7：由 goal 规划成功时创建 PLANNING run、写 llm_call，再执行并落库步骤
     */
    @Test
    void plansFromGoalExecutesAndRecordsLlmCall() {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        InMemoryLlmCallRepository llmCalls = new InMemoryLlmCallRepository();
        PlanSpec plan = new PlanSpec("calculate from llm", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "2 + 3"), List.of())));
        LlmResponse response = new LlmResponse(
                "{\"goal\":\"calculate from llm\",\"steps\":[]}", "qwen3.8-flash", 100, 20);
        Planner planner = goal -> new PlanningResult(
                plan, response, "system:\nS\n\nuser:\n" + goal);
        WorkflowRunService service = service(
                repository, llmCalls, planner, new CalculatorTool());

        RunDetail detail = service.executeFromGoal("calculate 2 + 3");

        assertThat(detail.status()).isEqualTo(RunStatus.SUCCEEDED);
        assertThat(detail.plan()).isSameAs(plan);
        assertThat(detail.steps())
                .extracting(StepTrace::status)
                .containsExactly(StepRunStatus.SUCCEEDED);
        assertThat(repository.start().plannerMode()).isEqualTo("LLM");
        assertThat(repository.start().status()).isEqualTo(RunStatus.PLANNING);

        List<LlmCall> calls = llmCalls.findByRunId(detail.runId());
        assertThat(calls).hasSize(1);
        LlmCall call = calls.get(0);
        assertThat(call.callSeq()).isEqualTo(1);
        assertThat(call.purpose()).isEqualTo(LlmCallPurpose.PLAN);
        assertThat(call.status()).isEqualTo("SUCCEEDED");
        assertThat(call.requestText()).contains("system:").contains("calculate 2 + 3");
        assertThat(call.rawResponse()).isEqualTo(response.text());
        assertThat(call.model()).isEqualTo("qwen3.8-flash");
        assertThat(call.promptTokens()).isEqualTo(100);
        assertThat(call.completionTokens()).isEqualTo(20);
        assertThat(call.errorClass()).isNull();
        assertThat(call.latencyMs()).isGreaterThanOrEqualTo(0);
    }

    /**
     * 测试8：模型调用抛异常时记录失败 llm_call，run 收口为 FAILED 且不创建步骤
     */
    @Test
    void recordsFailedLlmCallWhenPlannerThrows() {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        InMemoryLlmCallRepository llmCalls = new InMemoryLlmCallRepository();
        Planner planner = goal -> {
            throw new LlmClientException("network down");
        };
        WorkflowRunService service = service(
                repository, llmCalls, planner, new CalculatorTool());

        RunDetail detail = service.executeFromGoal("find anime");

        assertThat(detail.status()).isEqualTo(RunStatus.FAILED);
        assertThat(detail.errorMessage()).contains("network down");
        assertThat(detail.plan()).isNull();
        assertThat(detail.steps()).isEmpty();
        assertThat(repository.results()).isEmpty();

        List<LlmCall> calls = llmCalls.findByRunId(detail.runId());
        assertThat(calls).hasSize(1);
        LlmCall call = calls.get(0);
        assertThat(call.status()).isEqualTo("FAILED");
        assertThat(call.errorClass()).isEqualTo("LLM_CLIENT_ERROR");
        assertThat(call.errorMessage()).contains("network down");
        assertThat(call.rawResponse()).isNull();
        assertThat(call.model()).isNull();
    }

    /**
     * 测试9：模型给出非法计划时，保留成功的 llm_call，run 失败且不创建步骤
     */
    @Test
    void failsRunWhenGeneratedPlanIsInvalid() {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        InMemoryLlmCallRepository llmCalls = new InMemoryLlmCallRepository();
        PlanSpec invalidPlan = new PlanSpec("bad plan", List.of(
                new StepSpec("s1", "missing", Map.of(), List.of())));
        Planner planner = goal -> new PlanningResult(
                invalidPlan,
                new LlmResponse("{}", "fake-model", 10, 2),
                "request");
        WorkflowRunService service = service(
                repository, llmCalls, planner, new CalculatorTool());

        RunDetail detail = service.executeFromGoal("bad goal");

        assertThat(detail.status()).isEqualTo(RunStatus.FAILED);
        assertThat(detail.errorMessage()).contains("未注册的工具");
        assertThat(detail.plan()).isNull();
        assertThat(detail.steps()).isEmpty();
        assertThat(repository.results()).isEmpty();

        List<LlmCall> calls = llmCalls.findByRunId(detail.runId());
        assertThat(calls).hasSize(1);
        assertThat(calls.get(0).status()).isEqualTo("SUCCEEDED");
        assertThat(calls.get(0).purpose()).isEqualTo(LlmCallPurpose.PLAN);
        assertThat(calls.get(0).requestText()).isEqualTo("request");
    }

    /**
     * 测试10：空 goal 直接拒绝，不创建 run 也不记录 llm_call
     */
    @Test
    void rejectsBlankGoalWithoutCreatingRun() {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        InMemoryLlmCallRepository llmCalls = new InMemoryLlmCallRepository();
        WorkflowRunService service = service(
                repository, llmCalls, unusedPlanner(), new CalculatorTool());

        assertThatThrownBy(() -> service.executeFromGoal("  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("goal");

        assertThat(repository.start()).isNull();
        assertThat(llmCalls.all()).isEmpty();
    }

    private TestContext context(Tool... tools) {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        InMemoryLlmCallRepository llmCalls = new InMemoryLlmCallRepository();
        return new TestContext(
                service(repository, llmCalls, unusedPlanner(), tools),
                repository);
    }

    private WorkflowRunService service(RunRepository repository,
                                       InMemoryLlmCallRepository llmCalls,
                                       Planner planner,
                                       Tool... tools) {
        PlanValidator validator = new PlanValidator(new DefaultToolCatalog());
        StepRunner stepRunner = new StepRunner(
                new ToolRegistry(tools),
                new ToolInvoker(Duration.ofSeconds(5)));
        ParallelExecutor executor = new ParallelExecutor(stepRunner, 2);
        return new WorkflowRunService(
                repository, validator, executor, planner, llmCalls);
    }

    private Planner unusedPlanner() {
        return goal -> {
            throw new IllegalStateException("scripted 路径不应调用 planner");
        };
    }

    private record TestContext(WorkflowRunService service,
                               InMemoryRunRepository repository) {
    }
}
