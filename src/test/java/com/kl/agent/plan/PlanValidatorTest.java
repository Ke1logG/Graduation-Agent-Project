package com.kl.agent.plan;

import com.kl.agent.tool.DefaultToolCatalog;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PlanValidator 的夹具测试：合法计划必须零错误，非法计划必须报出指定错误码；
 * 另外覆盖 L3 的步数预算、路径白名单和排序字段白名单。
 */
class PlanValidatorTest {

    /** 8 个合法夹具：每条都应通过 L1–L3 校验。 */
    private static final List<String> VALID_FIXTURES = List.of(
            "valid/two-step.json",
            "valid/single-step.json",
            "valid/parallel-steps.json",
            "valid/file-reader.json",
            "valid/reference-chain.json",
            "valid/empty-depends-on.json",
            "valid/markdown-fenced.json",
            "valid/prose-prefix.json"
    );

    /** 15 个非法夹具：每条都必须报出这里指定的错误码。 */
    private static final Map<String, PlanErrorCode> INVALID_FIXTURES = Map.ofEntries(
            Map.entry("invalid/empty-steps.json", PlanErrorCode.EMPTY_PLAN),
            Map.entry("invalid/unknown-tool.json", PlanErrorCode.UNKNOWN_TOOL),
            Map.entry("invalid/missing-arg.json", PlanErrorCode.MISSING_ARG),
            Map.entry("invalid/arg-type.json", PlanErrorCode.INVALID_ARG_TYPE),
            Map.entry("invalid/duplicate-step-id.json", PlanErrorCode.DUPLICATE_STEP_ID),
            Map.entry("invalid/missing-dependency.json", PlanErrorCode.UNKNOWN_DEPENDENCY),
            Map.entry("invalid/self-dependency.json", PlanErrorCode.SELF_DEPENDENCY),
            Map.entry("invalid/cycle.json", PlanErrorCode.CYCLE),
            Map.entry("invalid/unknown-reference.json", PlanErrorCode.UNKNOWN_REFERENCE),
            Map.entry("invalid/reference-without-dependency.json", PlanErrorCode.MISSING_DEPENDENCY),
            Map.entry("invalid/null-dependencies.json", PlanErrorCode.INVALID_DEPENDENCIES),
            Map.entry("invalid/too-many-steps.json", PlanErrorCode.TOO_MANY_STEPS),
            Map.entry("invalid/unsafe-path.json", PlanErrorCode.UNSAFE_PATH),
            Map.entry("invalid/path-outside-allowlist.json", PlanErrorCode.UNSAFE_PATH),
            Map.entry("invalid/invalid-sort-field.json", PlanErrorCode.INVALID_SORT_FIELD)
    );

    private final PlanParser parser = new PlanParser(new ObjectMapper());
    private final PlanValidator validator = new PlanValidator(new DefaultToolCatalog());

    /** 8 个合法夹具逐一解析并校验，结果必须零错误。 */
    @Test
    void validFixturesPass() {
        for (String fixture : VALID_FIXTURES) {
            PlanSpec plan = parser.parse(read(fixture));
            ValidationResult result = validator.validate(plan);

            assertThat(result.errors())
                    .as("fixture: %s", fixture)
                    .isEmpty();
        }
    }

    /** 15 个非法夹具：每个都必须报出映射表里指定的错误码。 */
    @Test
    void invalidFixturesAreRejectedWithExpectedCode() {
        for (Map.Entry<String, PlanErrorCode> entry : INVALID_FIXTURES.entrySet()) {
            PlanSpec plan = parser.parse(read(entry.getKey()));
            ValidationResult result = validator.validate(plan);

            assertThat(result.errors())
                    .as("fixture: %s", entry.getKey())
                    .extracting(PlanError::code)
                    .contains(entry.getValue());
        }
    }

    /** JSON 截断的夹具应在解析层（L0）被拒，不进入校验器。 */
    @Test
    void malformedJsonIsRejectedByParser() {
        assertThatThrownBy(() -> parser.parse(read("malformed/truncated.json")))
                .isInstanceOf(PlanParseException.class);
    }

    /** L3 步数预算：21 步超过默认上限 20，应报 TOO_MANY_STEPS。 */
    @Test
    void rejectsTooManySteps() {
        List<StepSpec> steps = new ArrayList<>();
        for (int i = 1; i <= 21; i++) {
            steps.add(new StepSpec(
                    "s" + i,
                    "calculator",
                    Map.of("expression", "1 + 1"),
                    List.of()));
        }

        assertHasError(new PlanSpec("too many steps", steps), PlanErrorCode.TOO_MANY_STEPS);
    }

    /** L3 路径白名单：含 ../ 的路径穿越应报 UNSAFE_PATH。 */
    @Test
    void rejectsPathTraversal() {
        assertHasError(writerPlan("runs/../secret.json"), PlanErrorCode.UNSAFE_PATH);
    }

    /** L3 路径白名单：相对路径但不在 writer 允许前缀 runs/ 内应报 UNSAFE_PATH。 */
    @Test
    void rejectsPathOutsideAllowlist() {
        assertHasError(writerPlan("tmp/out.json"), PlanErrorCode.UNSAFE_PATH);
    }

    /** L3 路径白名单：writer 不允许写入 data/demo/ 输入目录。 */
    @Test
    void rejectsWriterPathUnderDemo() {
        assertHasError(writerPlan("data/demo/out.json"), PlanErrorCode.UNSAFE_PATH);
    }

    /** L3 路径白名单：file_reader 可以读取 data/demo/ 下的文件。 */
    @Test
    void acceptsReaderPathUnderDemo() {
        PlanSpec plan = new PlanSpec("read demo", List.of(new StepSpec(
                "s1", "file_reader",
                Map.of("path", "data/demo/anime_ids.json"),
                List.of())));

        assertThat(validator.validate(plan).errors()).isEmpty();
    }

    /** L3 路径白名单：整串 $sN 路径引用在计划期无法判断前缀，应放行给运行期检查。 */
    @Test
    void acceptsReferencePathArgument() {
        PlanSpec plan = new PlanSpec("dynamic path", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 + 1"), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "$s1.path", "content", "value"),
                        List.of("s1"))));

        assertThat(validator.validate(plan).errors()).isEmpty();
    }

    /** L2：重复依赖应报 DUPLICATE_DEPENDENCY，与 StepGraph 的规则保持一致。 */
    @Test
    void rejectsDuplicateDependencies() {
        PlanSpec plan = new PlanSpec("duplicate dependency", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 + 1"), List.of()),
                new StepSpec("s2", "calculator",
                        Map.of("expression", "2 + 2"), List.of("s1", "s1"))));

        assertHasError(plan, PlanErrorCode.DUPLICATE_DEPENDENCY);
    }

    /** L3 路径白名单：data/demo-evil 不是 data/demo 的子目录，前缀相似也不放行。 */
    @Test
    void rejectsPathPrefixDisguise() {
        assertHasError(writerPlan("data/demo-evil/x.json"), PlanErrorCode.UNSAFE_PATH);
    }

    /** L3 路径白名单：绝对路径（如 C:/...）应报 UNSAFE_PATH。 */
    @Test
    void rejectsAbsolutePath() {
        assertHasError(writerPlan("C:/Windows/out.json"), PlanErrorCode.UNSAFE_PATH);
    }

    /** 对照组：runs/ 下的相对路径应通过校验。 */
    @Test
    void acceptsAllowedWriterPath() {
        assertThat(validator.validate(writerPlan("runs/out.json")).errors()).isEmpty();
    }

    /** L3 排序字段白名单：rank_anime 的 sortBy 不在白名单内应报 INVALID_SORT_FIELD。 */
    @Test
    void rejectsUnknownSortField() {
        assertHasError(rankPlan("title"), PlanErrorCode.INVALID_SORT_FIELD);
    }

    /** 对照组：score 是允许的排序字段，应通过校验。 */
    @Test
    void acceptsAllowedSortField() {
        assertThat(validator.validate(rankPlan("score")).errors()).isEmpty();
    }

    /**
     * L1 类型校验：整串 $sN 引用在解析前是字符串，
     * 而目标参数可能是 List/Number，校验期应放行，真实类型留给运行期检查。
     */
    @Test
    void acceptsReferenceArgumentsForNonStringParameters() {
        PlanSpec plan = new PlanSpec("reference types", List.of(
                new StepSpec("s1", "filter_anime",
                        Map.of("minScore", 8.5, "limit", 5), List.of()),
                new StepSpec("s2", "rank_anime",
                        Map.of("animeIds", "$s1.ids", "sortBy", "score"),
                        List.of("s1")),
                new StepSpec("s3", "get_anime_detail",
                        Map.of("animeId", "$s1.ids[0]"), List.of("s1"))
        ));

        assertThat(validator.validate(plan).errors()).isEmpty();
    }

    /** 构造单步 writer 计划，用于路径白名单测试。 */
    private PlanSpec writerPlan(String path) {
        return new PlanSpec("write a file", List.of(new StepSpec(
                "s1",
                "writer",
                Map.of("path", path, "content", "hello"),
                List.of())));
    }

    /** 构造单步 rank_anime 计划，用于排序字段白名单测试。 */
    private PlanSpec rankPlan(String sortBy) {
        return new PlanSpec("rank anime", List.of(new StepSpec(
                "s1",
                "rank_anime",
                Map.of("sortBy", sortBy),
                List.of())));
    }

    /** 断言校验结果中包含指定错误码。 */
    private void assertHasError(PlanSpec plan, PlanErrorCode expected) {
        assertThat(validator.validate(plan).errors())
                .extracting(PlanError::code)
                .contains(expected);
    }

    /** 从 classpath 读取夹具文本；资源缺失时直接断言失败。 */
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
