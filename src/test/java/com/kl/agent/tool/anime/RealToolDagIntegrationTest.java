package com.kl.agent.tool.anime;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.kl.agent.engine.ExecutionResult;
import com.kl.agent.engine.ParallelExecutor;
import com.kl.agent.engine.StepResult;
import com.kl.agent.engine.StepRunner;
import com.kl.agent.engine.StepStatus;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;

/**
 * 用真实工具跑一条 search_anime -> writer 的 DAG。
 *
 * <pre>
 * mvn -Dtest=RealToolDagIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class RealToolDagIntegrationTest {

    private static final Path OUTPUT = Path.of("runs/p1-3d-test.json");

    @Autowired
    private ToolRegistry toolRegistry;

    @Test
    void runsSearchThenWriterWithRealTools() throws Exception {
        PlanSpec plan = new PlanSpec("real tool DAG", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren", "limit", 3), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/p1-3d-test.json", "content", "$s1.items"),
                        List.of("s1"))
        ));

        ParallelExecutor executor = new ParallelExecutor(
                new StepRunner(toolRegistry, new ToolInvoker(Duration.ofSeconds(10))),
                2);

        try {
            ExecutionResult result = executor.execute(plan);

            assertThat(result.success()).isTrue();
            assertThat(result.steps())
                    .extracting(StepResult::status)
                    .containsOnly(StepStatus.SUCCEEDED);
            assertThat(Files.exists(OUTPUT)).isTrue();
            assertThat(Files.readString(OUTPUT, StandardCharsets.UTF_8))
                    .containsIgnoringCase("Frieren");
        } finally {
            Files.deleteIfExists(OUTPUT);
        }
    }
}
