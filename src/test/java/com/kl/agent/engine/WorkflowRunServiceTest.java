package com.kl.agent.engine;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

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

        StepRunner stepRunner = new StepRunner(
                new ToolRegistry(new CalculatorTool()),
                new ToolInvoker(Duration.ofSeconds(5)));
        WorkflowRunService service = new WorkflowRunService(
                failingOnce,
                new PlanValidator(new DefaultToolCatalog()),
                new ParallelExecutor(stepRunner, 2));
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

    private TestContext context(Tool... tools) {
        InMemoryRunRepository repository = new InMemoryRunRepository();
        PlanValidator validator = new PlanValidator(new DefaultToolCatalog());
        StepRunner stepRunner = new StepRunner(
                new ToolRegistry(tools),
                new ToolInvoker(Duration.ofSeconds(5)));
        ParallelExecutor executor = new ParallelExecutor(stepRunner, 2);
        return new TestContext(
                new WorkflowRunService(repository, validator, executor),
                repository);
    }

    private record TestContext(WorkflowRunService service,
                               InMemoryRunRepository repository) {
    }
}
