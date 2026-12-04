package com.kl.agent.config;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.kl.agent.tool.ToolCatalog;
import com.kl.agent.tool.ToolDefinition;
import com.kl.agent.tool.ToolRegistry;

@SpringBootTest
class ToolRegistrationTest {

    @Autowired
    private ToolCatalog toolCatalog;

    @Autowired
    private ToolRegistry toolRegistry;

    /**
     * 测试：目录定义与注册工具一一对应，且工具名没有重复
     */
    @Test
    void catalogAndRegistryMatch() {
        Set<String> catalogNames = toolCatalog.definitions().stream()
                .map(ToolDefinition::name)
                .collect(Collectors.toSet());

        assertThat(catalogNames).containsExactlyInAnyOrder(
                "search_anime", "get_anime_detail", "filter_anime",
                "rank_anime", "compare_anime", "calculator",
                "writer", "file_reader");

        assertThat(toolRegistry.names())
                .containsExactlyInAnyOrderElementsOf(catalogNames);

        for (String name : catalogNames) {
            assertThat(toolRegistry.find(name))
                    .as("registered tool: %s", name)
                    .isPresent();
            assertThat(toolRegistry.find(name).orElseThrow().name()).isEqualTo(name);
        }
    }
}
