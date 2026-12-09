package com.kl.agent.engine;

import java.nio.charset.StandardCharsets;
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
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * P1-5a 场景验收：20 个脚本计划走完“校验 → DAG 执行 → 落库”的完整链路。
 *
 * <p>与工具单测的区别：这里每个场景都通过 {@link WorkflowRunService} 执行，
 * 并检查真实的 step_run 记录，用来证明工具能作为计划节点被正确调度和持久化。</p>
 *
 * <p>覆盖要求：8 个工具、串行链、并行分支、跨步引用、失败传播。</p>
 *
 * <pre>
 * mvn -Dtest=ScenarioAcceptanceTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class ScenarioAcceptanceTest {

    private static final String OUTPUT_DIR = "runs/p1-5a";

    @Autowired
    private WorkflowRunService runService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    // ==================== 单工具场景 ====================

    /**
     * 场景 1：calculator 单独作为计划节点，验证基础计算工具能被执行和落库。
     */
    @Test
    void scenario01CalculatorOnly() {
        PlanSpec plan = plan("calculate (12 + 3) * 2 / 5",
                step("s1", "calculator", Map.of("expression", "(12 + 3) * 2 / 5")));

        runScenario("scenario01", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "\"value\":6"),
                Map.of());
    }

    /**
     * 场景 2：file_reader 读取仓库内的 demo 文本，验证读取工具可作为计划入口。
     */
    @Test
    void scenario02FileReaderOnly() {
        PlanSpec plan = plan("read demo task input",
                step("s1", "file_reader", Map.of("path", "data/demo/task_input.txt")));

        runScenario("scenario02", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "high-rated"),
                Map.of());
    }

    /**
     * 场景 3：writer 单独写入白名单路径，验证副作用工具能被执行。
     */
    @Test
    void scenario03WriterOnly() {
        String output = OUTPUT_DIR + "/writer-only.txt";
        PlanSpec plan = plan("write a demo file",
                step("s1", "writer",
                        Map.of("path", output, "content", "p1-5a writer payload")));

        runScenario("scenario03", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "\"written\":true"),
                Map.of(output, "p1-5a writer payload"));
    }

    /**
     * 场景 4：search_anime 单步查询，验证动漫数据工具的 items/count 结构。
     */
    @Test
    void scenario04SearchAnimeOnly() {
        PlanSpec plan = plan("find Frieren",
                step("s1", "search_anime", Map.of("query", "Frieren", "limit", 2)));

        runScenario("scenario04", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "Sousou no Frieren"),
                Map.of());
    }

    /**
     * 场景 5：get_anime_detail 用固定 id 查询，验证详情工具和外连接字段。
     */
    @Test
    void scenario05AnimeDetailOnly() {
        PlanSpec plan = plan("get Frieren detail",
                step("s1", "get_anime_detail", Map.of("animeId", 52991)));

        runScenario("scenario05", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "Sousou no Frieren"),
                Map.of());
    }

    /**
     * 场景 6：filter_anime 按评分筛选，验证条件筛选的 ids/count 输出。
     */
    @Test
    void scenario06FilterAnimeOnly() {
        PlanSpec plan = plan("filter high score anime",
                step("s1", "filter_anime", Map.of("minScore", 8.5, "limit", 5)));

        runScenario("scenario06", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "\"count\":5"),
                Map.of());
    }

    /**
     * 场景 7：rank_anime 用固定 id 列表排序，验证排序工具的参数契约。
     */
    @Test
    void scenario07RankAnimeOnly() {
        PlanSpec plan = plan("rank three anime",
                step("s1", "rank_anime", Map.of(
                        "animeIds", List.of(5114, 121, 52991),
                        "sortBy", "score",
                        "order", "desc",
                        "limit", 3)));

        runScenario("scenario07", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "Sousou no Frieren"),
                Map.of());
    }

    /**
     * 场景 8：compare_anime 用固定 id 列表比较，验证批量查询和 missingIds。
     */
    @Test
    void scenario08CompareAnimeOnly() {
        PlanSpec plan = plan("compare three anime",
                step("s1", "compare_anime",
                        Map.of("animeIds", List.of(5114, 121, 52991))));

        runScenario("scenario08", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED),
                Map.of("s1", "Fullmetal Alchemist: Brotherhood"),
                Map.of());
    }

    // ==================== 串行链与跨步引用 ====================

    /**
     * 场景 9：search → detail，用 {code $s1.items[0].id} 把上一步结果传给下一步。
     */
    @Test
    void scenario09SearchThenDetail() {
        PlanSpec plan = plan("search Frieren then read detail",
                step("s1", "search_anime", Map.of("query", "Frieren", "limit", 1)),
                dependentStep("s2", "get_anime_detail",
                        Map.of("animeId", "$s1.items[0].id"), "s1"));

        runScenario("scenario09", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED, StepRunStatus.SUCCEEDED),
                Map.of("s2", "genres"),
                Map.of());
    }

    /**
     * 场景 10：calculator → writer，把计算结果写入文件，验证标量引用。
     */
    @Test
    void scenario10CalculatorThenWriter() {
        String output = OUTPUT_DIR + "/calc-result.json";
        PlanSpec plan = plan("calculate then write result",
                step("s1", "calculator", Map.of("expression", "2 + 3 * 4")),
                dependentStep("s2", "writer",
                        Map.of("path", output, "content", "$s1.value"), "s1"));

        runScenario("scenario10", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED, StepRunStatus.SUCCEEDED),
                Map.of("s2", "\"written\":true"),
                Map.of(output, "14"));
    }

    /**
     * 场景 11：filter → rank，把 filter 的 ids 列表传给 rank_anime。
     */
    @Test
    void scenario11FilterThenRank() {
        PlanSpec plan = plan("filter then rank by members",
                step("s1", "filter_anime", Map.of("minScore", 8.5, "limit", 10)),
                dependentStep("s2", "rank_anime", Map.of(
                        "animeIds", "$s1.ids",
                        "sortBy", "members",
                        "order", "desc",
                        "limit", 3), "s1"));

        runScenario("scenario11", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED, StepRunStatus.SUCCEEDED),
                Map.of("s2", "\"count\":3"),
                Map.of());
    }

    /**
     * 场景 12：filter → compare，验证 ids 列表引用可跨工具类型复用。
     */
    @Test
    void scenario12FilterThenCompare() {
        PlanSpec plan = plan("filter high-rated TV then compare",
                step("s1", "filter_anime", Map.of(
                        "type", "TV", "minScore", 9.0, "limit", 3)),
                dependentStep("s2", "compare_anime",
                        Map.of("animeIds", "$s1.ids"), "s1"));

        runScenario("scenario12", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED, StepRunStatus.SUCCEEDED),
                Map.of("s2", "\"count\":3"),
                Map.of());
    }

    /**
     * 场景 13：filter → rank → writer，三段链式引用，生成 top5 JSON 文件。
     */
    @Test
    void scenario13FilterRankThenWrite() {
        String output = OUTPUT_DIR + "/top5.json";
        PlanSpec plan = plan("filter rank top5 then write",
                step("s1", "filter_anime", Map.of("minScore", 8.5, "limit", 10)),
                dependentStep("s2", "rank_anime", Map.of(
                        "animeIds", "$s1.ids",
                        "sortBy", "score",
                        "order", "desc",
                        "limit", 5), "s1"),
                dependentStep("s3", "writer",
                        Map.of("path", output, "content", "$s2.items"), "s2"));

        runScenario("scenario13", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED),
                Map.of("s3", "\"written\":true"),
                Map.of(output, "\"title\""));
    }

    /**
     * 场景 14：search → detail → writer，两条引用串起来，标题写入文件。
     */
    @Test
    void scenario14SearchDetailThenWrite() {
        String output = OUTPUT_DIR + "/frieren-title.txt";
        PlanSpec plan = plan("search detail then write title",
                step("s1", "search_anime", Map.of("query", "Frieren", "limit", 1)),
                dependentStep("s2", "get_anime_detail",
                        Map.of("animeId", "$s1.items[0].id"), "s1"),
                dependentStep("s3", "writer",
                        Map.of("path", output, "content", "$s2.title"), "s2"));

        runScenario("scenario14", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED),
                Map.of("s3", "\"written\":true"),
                Map.of(output, "Sousou no Frieren"));
    }

    // ==================== 并行分支 ====================

    /**
     * 场景 15：两个无依赖的 search 并行执行，验证 DAG 会产生多个就绪步骤。
     */
    @Test
    void scenario15TwoParallelSearches() {
        PlanSpec plan = plan("search two anime in parallel",
                step("s1", "search_anime", Map.of("query", "Frieren", "limit", 1)),
                step("s2", "search_anime", Map.of("query", "Fullmetal", "limit", 2)));

        runScenario("scenario15", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED, StepRunStatus.SUCCEEDED),
                Map.of("s2", "Fullmetal Alchemist: Brotherhood"),
                Map.of());
    }

    /**
     * 场景 16：calculator + file_reader + search 三条并行分支，验证混合工具并发。
     */
    @Test
    void scenario16ThreeParallelMixedTools() {
        PlanSpec plan = plan("run three independent tools",
                step("s1", "calculator", Map.of("expression", "5 * 5")),
                step("s2", "file_reader", Map.of("path", "data/demo/task_input.txt")),
                step("s3", "search_anime", Map.of("query", "Gintama", "limit", 3)));

        runScenario("scenario16", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED),
                Map.of("s1", "\"value\":25"),
                Map.of());
    }

    /**
     * 场景 17：菱形结构（s1 → s2，s1 → s3 的独立分支，最后 s4 汇合）。
     * s3 与 s2 并行，s4 同时依赖两者，验证汇合节点等待所有前置。
     */
    @Test
    void scenario17DiamondParallelJoin() {
        String output = OUTPUT_DIR + "/diamond.txt";
        PlanSpec plan = plan("parallel detail and calculation then join",
                step("s1", "search_anime", Map.of("query", "Frieren", "limit", 1)),
                dependentStep("s2", "get_anime_detail",
                        Map.of("animeId", "$s1.items[0].id"), "s1"),
                step("s3", "calculator", Map.of("expression", "10 - 3")),
                dependentStep("s4", "writer",
                        Map.of("path", output, "content", "$s2.title"), "s2", "s3"));

        runScenario("scenario17", plan,
                RunStatus.SUCCEEDED,
                List.of(StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED,
                        StepRunStatus.SUCCEEDED),
                Map.of("s4", "\"written\":true"),
                Map.of(output, "Sousou no Frieren"));
    }

    // ==================== 失败传播 ====================

    /**
     * 场景 18：calculator 除零失败，下游 writer 未执行，落库为 FAILED_FINAL + SKIPPED。
     */
    @Test
    void scenario18DivideByZeroSkipsDownstream() {
        PlanSpec plan = plan("divide by zero then write",
                step("s1", "calculator", Map.of("expression", "1 / 0")),
                dependentStep("s2", "writer", Map.of(
                        "path", OUTPUT_DIR + "/never-divide.txt",
                        "content", "never"), "s1"));

        runScenario("scenario18", plan,
                RunStatus.FAILED,
                List.of(StepRunStatus.FAILED_FINAL, StepRunStatus.SKIPPED),
                Map.of(),
                Map.of());
    }

    /**
     * 场景 19：详情查询的 id 不存在，工具报错并阻断下游 calculator。
     */
    @Test
    void scenario19MissingAnimeSkipsDownstream() {
        PlanSpec plan = plan("detail missing anime then calculate",
                step("s1", "get_anime_detail", Map.of("animeId", 999_999)),
                dependentStep("s2", "calculator",
                        Map.of("expression", "1 + 1"), "s1"));

        runScenario("scenario19", plan,
                RunStatus.FAILED,
                List.of(StepRunStatus.FAILED_FINAL, StepRunStatus.SKIPPED),
                Map.of(),
                Map.of());
    }

    /**
     * 场景 20：file_reader 读取不存在的文件，下游 writer 被跳过。
     */
    @Test
    void scenario20MissingFileSkipsDownstream() {
        PlanSpec plan = plan("read missing file then write",
                step("s1", "file_reader",
                        Map.of("path", "data/demo/does-not-exist.txt")),
                dependentStep("s2", "writer", Map.of(
                        "path", OUTPUT_DIR + "/never-read.txt",
                        "content", "never"), "s1"));

        runScenario("scenario20", plan,
                RunStatus.FAILED,
                List.of(StepRunStatus.FAILED_FINAL, StepRunStatus.SKIPPED),
                Map.of(),
                Map.of());
    }

    // ==================== 公共执行与断言 ====================

    /**
     * 执行一个场景并断言完整链路：
     * 1. run 状态和步骤状态；
     * 2. step_run 行数等于计划步骤数（证明每步都落库）；
     * 3. 指定步骤的输出片段；
     * 4. 指定文件的副作用。
     *
     * <p>无论断言是否失败，最后都清理本次运行的数据库记录和输出文件。</p>
     */
    private RunDetail runScenario(String prompt,
                                  PlanSpec plan,
                                  RunStatus expectedRunStatus,
                                  List<StepRunStatus> expectedStepStatuses,
                                  Map<String, String> expectedStepOutputs,
                                  Map<String, String> expectedFiles) {
        assertThat(expectedStepStatuses).hasSize(plan.steps().size());
        RunDetail detail = null;
        try {
            detail = runService.execute(prompt, plan);

            // 1. 运行级断言：最终状态与完成时间
            assertThat(detail.status()).isEqualTo(expectedRunStatus);
            assertThat(detail.finishedAt()).isNotNull();

            // 步骤按计划顺序返回，逐个检查持久化状态
            assertThat(detail.steps())
                    .extracting(StepTrace::stepId)
                    .containsExactlyElementsOf(plan.steps().stream()
                            .map(StepSpec::id)
                            .toList());
            assertThat(detail.steps())
                    .extracting(StepTrace::status)
                    .containsExactlyElementsOf(expectedStepStatuses);

            // 2. 落库断言：step_run 行数与计划步骤数一致
            assertThat(jdbcClient.sql(
                            "SELECT COUNT(*) FROM step_run WHERE run_id = ?")
                    .param(detail.runId())
                    .query(Integer.class)
                    .single()).isEqualTo(plan.steps().size());

            // 成功运行时，汇总输出不应为空
            if (expectedRunStatus == RunStatus.SUCCEEDED) {
                assertThat(detail.finalOutput()).isInstanceOf(Map.class);
                assertThat((Map<?, ?>) detail.finalOutput()).isNotEmpty();
            }

            // 3. 步骤输出断言：把持久化后的 JSON 重新序列化，检查关键片段
            for (Map.Entry<String, String> entry : expectedStepOutputs.entrySet()) {
                StepTrace trace = findStep(detail, entry.getKey());
                assertThat(objectMapper.writeValueAsString(trace.output()))
                        .as("步骤 %s 的输出应包含 %s", entry.getKey(), entry.getValue())
                        .contains(entry.getValue());
            }

            // 4. 文件副作用断言
            for (Map.Entry<String, String> entry : expectedFiles.entrySet()) {
                Path path = Path.of(entry.getKey());
                assertThat(Files.exists(path))
                        .as("输出文件应存在: %s", path)
                        .isTrue();
                assertThat(Files.readString(path, StandardCharsets.UTF_8))
                        .contains(entry.getValue());
            }

            return detail;
        } catch (Exception e) {
            throw new AssertionError("场景执行失败: " + prompt, e);
        } finally {
            // 清理数据库和文件，避免污染后续场景
            if (detail != null) {
                jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                        .param(detail.runId())
                        .update();
            }
            for (String path : expectedFiles.keySet()) {
                try {
                    Files.deleteIfExists(Path.of(path));
                } catch (Exception ignored) {
                    // 清理失败不应掩盖真正的断言错误
                }
            }
        }
    }

    /**
     * 按 stepId 找到持久化步骤，找不到直接断言失败。
     */
    private StepTrace findStep(RunDetail detail, String stepId) {
        return detail.steps().stream()
                .filter(step -> stepId.equals(step.stepId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到步骤: " + stepId));
    }

    // ==================== 场景构造小工具 ====================

    private static PlanSpec plan(String goal, StepSpec... steps) {
        return new PlanSpec(goal, List.of(steps));
    }

    private static StepSpec step(String id, String tool, Map<String, Object> args) {
        return new StepSpec(id, tool, args, List.of());
    }

    private static StepSpec dependentStep(String id, String tool,
                                          Map<String, Object> args,
                                          String... dependsOn) {
        return new StepSpec(id, tool, args, List.of(dependsOn));
    }
}
