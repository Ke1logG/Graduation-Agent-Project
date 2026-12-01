package com.kl.agent.tool;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class DefaultToolCatalogTest {

    private final DefaultToolCatalog catalog = new DefaultToolCatalog();

    /**
     * 测试1：目录包含 P1 计划的 8 个工具，并能按名称查到 schema
     */
    @Test
    void containsAllPlannedTools() {
        assertThat(catalog.definitions())
                .extracting(ToolDefinition::name)
                .containsExactlyInAnyOrder(
                        "search_anime", "get_anime_detail", "filter_anime",
                        "rank_anime", "compare_anime", "calculator",
                        "writer", "file_reader");

        assertThat(catalog.findSchema("writer"))
                .hasValueSatisfying(schema ->
                        assertThat(schema.requiredArguments())
                                .containsExactlyInAnyOrder("path", "content"));
    }

    /**
     * 测试2：未知工具和 null 都返回空，不抛异常
     */
    @Test
    void returnsEmptyForUnknownTool() {
        assertThat(catalog.find("missing")).isEmpty();
        assertThat(catalog.find(null)).isEmpty();
        assertThat(catalog.findSchema("missing")).isEmpty();
    }

    /**
     * 测试3：定义名与 schema 名不一致时直接拒绝，避免目录和校验器口径不一致
     */
    @Test
    void rejectsNameMismatch() {
        assertThatThrownBy(() -> new ToolDefinition(
                "writer",
                "写文件",
                new ToolSchema("file_writer", Map.of("path", String.class), Set.of("path"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("schema");
    }
}
