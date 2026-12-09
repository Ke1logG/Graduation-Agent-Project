package com.kl.agent.engine;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.kl.agent.plan.PlanError;
import com.kl.agent.plan.PlanErrorCode;
import com.kl.agent.plan.PlanParser;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.tool.ToolRegistry;

/**
 * P1-5b 非法计划验收：15 个夹具必须 100% 被拒，且拒绝发生在执行之前。
 *
 * <p>每个夹具都经过 {@link WorkflowRunService}，并断言三件事：</p>
 * <ol>
 *   <li>抛出 {@link InvalidPlanException}，且错误码符合预期；</li>
 *   <li>workflow_run 没有新增记录（校验失败不建 run）；</li>
 *   <li>ToolRegistry.find 从未被调用（0 次工具调用）。</li>
 * </ol>
 *
 * <pre>
 * mvn -Dtest=InvalidPlanAcceptanceTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class InvalidPlanAcceptanceTest {

    private static final String PROMPT_PREFIX = "invalid-acceptance:";

    @Autowired
    private WorkflowRunService runService;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 用 spy 观察工具注册表，验证非法计划从未进入执行阶段。
     */
    @MockitoSpyBean
    private ToolRegistry toolRegistry;

    private PlanParser parser;

    /**
     * 每个用例前重置解析器和调用记录，避免用例之间互相污染。
     */
    @BeforeEach
    void setUp() {
        parser = new PlanParser(objectMapper);
        clearInvocations(toolRegistry);
    }

    // ==================== 计划结构类错误 ====================

    /** 夹具 1：steps 为空，无法执行任何计划。 */
    @Test
    void rejectsEmptySteps() {
        assertRejected("invalid/empty-steps.json", PlanErrorCode.EMPTY_PLAN);
    }

    /** 夹具 2：工具名不在目录中，无法解析执行目标。 */
    @Test
    void rejectsUnknownTool() {
        assertRejected("invalid/unknown-tool.json", PlanErrorCode.UNKNOWN_TOOL);
    }

    /** 夹具 3：缺少工具声明的必填参数。 */
    @Test
    void rejectsMissingRequiredArgument() {
        assertRejected("invalid/missing-arg.json", PlanErrorCode.MISSING_ARG);
    }

    /** 夹具 4：字面量参数类型与工具契约不符。 */
    @Test
    void rejectsWrongArgumentType() {
        assertRejected("invalid/arg-type.json", PlanErrorCode.INVALID_ARG_TYPE);
    }

    // ==================== DAG 与引用类错误 ====================

    /** 夹具 5：两个步骤使用同一个 id，图无法唯一定位节点。 */
    @Test
    void rejectsDuplicateStepId() {
        assertRejected("invalid/duplicate-step-id.json", PlanErrorCode.DUPLICATE_STEP_ID);
    }

    /** 夹具 6：依赖了不存在的步骤。 */
    @Test
    void rejectsMissingDependency() {
        assertRejected("invalid/missing-dependency.json", PlanErrorCode.UNKNOWN_DEPENDENCY);
    }

    /** 夹具 7：步骤依赖自身。 */
    @Test
    void rejectsSelfDependency() {
        assertRejected("invalid/self-dependency.json", PlanErrorCode.SELF_DEPENDENCY);
    }

    /** 夹具 8：依赖图成环，Kahn 调度无法启动。 */
    @Test
    void rejectsCycle() {
        assertRejected("invalid/cycle.json", PlanErrorCode.CYCLE);
    }

    /** 夹具 9：引用了一个不存在的步骤 id。 */
    @Test
    void rejectsUnknownReference() {
        assertRejected("invalid/unknown-reference.json", PlanErrorCode.UNKNOWN_REFERENCE);
    }

    /** 夹具 10：引用了上游步骤，但没有在 dependsOn 中声明，执行顺序无法保证。 */
    @Test
    void rejectsReferenceWithoutDependency() {
        assertRejected("invalid/reference-without-dependency.json",
                PlanErrorCode.MISSING_DEPENDENCY);
    }

    /** 夹具 11：dependsOn 不是数组，DAG 无法构建。 */
    @Test
    void rejectsNullDependencies() {
        assertRejected("invalid/null-dependencies.json",
                PlanErrorCode.INVALID_DEPENDENCIES);
    }

    // ==================== L3 执行策略类错误 ====================

    /** 夹具 12：21 个步骤超过默认上限 20，避免超长计划和预算失控。 */
    @Test
    void rejectsTooManySteps() {
        assertRejected("invalid/too-many-steps.json", PlanErrorCode.TOO_MANY_STEPS);
    }

    /** 夹具 13：writer 路径包含 ..，试图逃出白名单目录。 */
    @Test
    void rejectsPathTraversal() {
        assertRejected("invalid/unsafe-path.json", PlanErrorCode.UNSAFE_PATH);
    }

    /** 夹具 14：writer 路径不在 runs/ 或 data/demo/ 下。 */
    @Test
    void rejectsPathOutsideAllowlist() {
        assertRejected("invalid/path-outside-allowlist.json", PlanErrorCode.UNSAFE_PATH);
    }

    /** 夹具 15：rank_anime 的 sortBy 不在白名单内，防止任意列排序。 */
    @Test
    void rejectsInvalidSortField() {
        assertRejected("invalid/invalid-sort-field.json",
                PlanErrorCode.INVALID_SORT_FIELD);
    }

    // ==================== 公共断言 ====================

    /**
     * 断言一个夹具被拒，并且没有产生任何执行痕迹。
     */
    private void assertRejected(String fixture, PlanErrorCode expectedCode) {
        PlanSpec plan = parser.parse(read(fixture));
        String prompt = PROMPT_PREFIX + fixture;

        try {
            runService.execute(prompt, plan);
            fail("非法计划应被拒绝: " + fixture);
        } catch (InvalidPlanException e) {
            // 1. 拒绝原因符合预期
            assertThat(e.errors())
                    .as("fixture: %s", fixture)
                    .extracting(PlanError::code)
                    .contains(expectedCode);
        }

        // 2. 校验失败不创建 workflow_run 记录
        assertThat(countRuns(prompt))
                .as("fixture: %s 不应创建运行记录", fixture)
                .isZero();

        // 3. 未进入执行阶段，工具注册表一次都没被查找
        verify(toolRegistry, never()).find(anyString());
    }

    private int countRuns(String prompt) {
        return jdbcClient.sql(
                        "SELECT COUNT(*) FROM workflow_run WHERE prompt = ?")
                .param(prompt)
                .query(Integer.class)
                .single();
    }

    /** 从 classpath 读取计划夹具；资源缺失直接断言失败。 */
    private String read(String fixture) {
        String path = "/plans/" + fixture;
        try (InputStream in = getClass().getResourceAsStream(path)) {
            assertThat(in).as("resource: %s", path).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read " + path, e);
        }
    }
}
