package com.kl.agent.config;

import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

import com.kl.agent.engine.JdbcLlmCallRepository;
import com.kl.agent.engine.JdbcRunRepository;
import com.kl.agent.engine.LlmCallRepository;
import com.kl.agent.engine.ParallelExecutor;
import com.kl.agent.llm.Planner;
import com.kl.agent.engine.RunRepository;
import com.kl.agent.engine.StepRunner;
import com.kl.agent.engine.WorkflowRunService;
import com.kl.agent.plan.PlanValidator;
import com.kl.agent.tool.ToolCatalog;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;

/**
 * 工作流运行相关 Bean 的装配。
 */
@Configuration
public class WorkflowConfiguration {

    private static final Duration TOOL_TIMEOUT = Duration.ofSeconds(30);
    private static final int PARALLELISM = 4;

    @Bean
    public PlanValidator planValidator(ToolCatalog toolCatalog) {
        return new PlanValidator(toolCatalog);
    }

    @Bean
    public RunRepository runRepository(JdbcClient jdbcClient,
                                       ObjectMapper objectMapper) {
        return new JdbcRunRepository(jdbcClient, objectMapper);
    }

    @Bean
    public LlmCallRepository llmCallRepository(JdbcClient jdbcClient) {
        return new JdbcLlmCallRepository(jdbcClient);
    }

    @Bean
    public ParallelExecutor parallelExecutor(ToolRegistry toolRegistry) {
        StepRunner stepRunner = new StepRunner(
                toolRegistry, new ToolInvoker(TOOL_TIMEOUT));
        return new ParallelExecutor(stepRunner, PARALLELISM);
    }

    @Bean
    public WorkflowRunService workflowRunService(RunRepository runRepository,
                                                 PlanValidator planValidator,
                                                 ParallelExecutor parallelExecutor,
                                                 Planner planner,
                                                 LlmCallRepository llmCallRepository) {
        return new WorkflowRunService(
                runRepository, planValidator, parallelExecutor,
                planner, llmCallRepository);
    }
}
