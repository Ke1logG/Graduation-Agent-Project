package com.kl.agent.config;

import java.nio.file.Path;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.tool.DefaultToolCatalog;
import com.kl.agent.tool.ToolCatalog;
import com.kl.agent.tool.ToolRegistry;
import com.kl.agent.tool.anime.AnimeQueryRepository;
import com.kl.agent.tool.anime.CompareAnimeTool;
import com.kl.agent.tool.anime.FilterAnimeTool;
import com.kl.agent.tool.anime.GetAnimeDetailTool;
import com.kl.agent.tool.anime.JdbcAnimeQueryRepository;
import com.kl.agent.tool.anime.RankAnimeTool;
import com.kl.agent.tool.anime.SearchAnimeTool;
import com.kl.agent.tool.basic.CalculatorTool;
import com.kl.agent.tool.basic.FileReaderTool;
import com.kl.agent.tool.basic.WriterTool;

/**
 * 真实工具与工具目录的装配。
 */
@Configuration
public class ToolConfiguration {

    /**
     * 提示词和校验器共享的工具定义。
     */
    @Bean
    public ToolCatalog toolCatalog() {
        return new DefaultToolCatalog();
    }

    @Bean
    public AnimeQueryRepository animeQueryRepository(JdbcClient jdbcClient) {
        return new JdbcAnimeQueryRepository(jdbcClient);
    }

    /**
     * 8 个真实工具组成的注册表。
     */
    @Bean
    public ToolRegistry toolRegistry(AnimeQueryRepository animeQueryRepository,
                                     ObjectMapper objectMapper) {
        Path workspace = Path.of(".");
        return new ToolRegistry(
                new SearchAnimeTool(animeQueryRepository),
                new GetAnimeDetailTool(animeQueryRepository),
                new FilterAnimeTool(animeQueryRepository),
                new RankAnimeTool(animeQueryRepository),
                new CompareAnimeTool(animeQueryRepository),
                new CalculatorTool(),
                new WriterTool(workspace, objectMapper),
                new FileReaderTool(workspace, objectMapper)
        );
    }
}
