package com.kl.agent.engine;

import java.time.Duration;
import java.util.List;
import java.util.Map;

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
