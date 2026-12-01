package com.kl.agent.llm;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

import com.kl.agent.tool.DefaultToolCatalog;
import com.kl.agent.tool.ToolCatalog;
import com.kl.agent.tool.ToolDefinition;
import com.kl.agent.tool.ToolSchema;

class PlanPromptBuilderTest {

    /**
     * 测试1：提示词必须包含计划结构、全部工具契约和引用语法
     */
    @Test
    void containsPlanContractAndTools() {
        String prompt = promptForDefaultCatalog();

        assertThat(prompt)
                .contains("\"goal\"")
                .contains("\"steps\"")
                .contains("\"dependsOn\"")
                .contains("search_anime")
                .contains("get_anime_detail")
                .contains("filter_anime")
                .contains("rank_anime")
                .contains("compare_anime")
                .contains("calculator")
                .contains("writer")
                .contains("file_reader")
                .contains("{\"content\": string, \"path\": string}")
                .contains("required: content, path")
                .contains("不要直接写 JSON 对象")
                .contains("$s1.items")
                .contains("runs/");
    }

    /**
     * 测试2：明确要求模型只输出 JSON，避免解析器处理自然语言
     */
    @Test
    void requiresJsonOnlyOutput() {
        String prompt = promptForDefaultCatalog();

        assertThat(prompt)
                .contains("只返回一个 JSON 对象")
                .contains("不要使用 Markdown");
    }

    /**
     * 测试3：工具段确实由目录生成，而不是写死在提示词里
     */
    @Test
    void generatesToolSectionFromCatalog() {
        ToolCatalog catalog = () -> List.of(new ToolDefinition(
                "echo",
                "回显文本。",
                new ToolSchema(
                        "echo",
                        Map.of("text", String.class),
                        Set.of("text"))
        ));

        String prompt = new PlanPromptBuilder(catalog).systemPrompt();

        assertThat(prompt)
                .contains("- echo: 回显文本。")
                .contains("{\"text\": string}")
                .contains("required: text")
                .doesNotContain("search_anime")
                .doesNotContain("writer");
    }

    private String promptForDefaultCatalog() {
        return new PlanPromptBuilder(new DefaultToolCatalog()).systemPrompt();
    }
}
