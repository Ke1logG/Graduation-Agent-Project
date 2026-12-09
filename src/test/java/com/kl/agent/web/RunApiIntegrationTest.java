package com.kl.agent.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * REST 端到端验收：真实 Spring 上下文 + MockMvc + MySQL + 真实工具。
 *
 * <pre>
 * mvn -Dtest=RunApiIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class RunApiIntegrationTest {

    private static final Path OUTPUT = Path.of("runs/p1-4d-test.json");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcClient jdbcClient;

    /**
     * 测试1：成功运行
     * POST 创建并执行 search_anime → writer，再 GET 查回两个成功步骤、输出文件和数据库记录。
     */
    @Test
    void createsAndReadsSuccessfulRunThroughHttp() throws Exception {
        PlanSpec plan = new PlanSpec("rest success", List.of(
                new StepSpec("s1", "search_anime",
                        Map.of("query", "Frieren", "limit", 2), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/p1-4d-test.json", "content", "$s1.items"),
                        List.of("s1"))
        ));

        String runId = null;
        try {
            MvcResult created = mockMvc.perform(post("/api/runs")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request("find Frieren and write", plan)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                    .andReturn();

            runId = readRunId(created);

            mockMvc.perform(get("/api/runs/{runId}", runId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.runId").value(runId))
                    .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.steps.length()").value(2))
                    .andExpect(jsonPath("$.steps[0].status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.steps[1].status").value("SUCCEEDED"));

            assertThat(Files.exists(OUTPUT)).isTrue();
            assertThat(jdbcClient.sql(
                            "SELECT COUNT(*) FROM step_run WHERE run_id = ?")
                    .param(runId)
                    .query(Integer.class)
                    .single()).isEqualTo(2);
        } finally {
            cleanup(runId);
        }
    }

    /**
     * 测试2：失败运行
     * calculator 除零失败，后续 writer 被跳过；POST 返回 FAILED，GET 查回 FAILED_FINAL 和 SKIPPED。
     */
    @Test
    void returnsFailedRunThroughHttp() throws Exception {
        PlanSpec plan = new PlanSpec("rest failure", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 / 0"), List.of()),
                new StepSpec("s2", "writer",
                        Map.of("path", "runs/p1-4d-test.json", "content", "never"),
                        List.of("s1"))
        ));

        String runId = null;
        try {
            MvcResult created = mockMvc.perform(post("/api/runs")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request("calculate", plan)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andReturn();

            runId = readRunId(created);

            mockMvc.perform(get("/api/runs/{runId}", runId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andExpect(jsonPath("$.steps[0].status").value("FAILED_FINAL"))
                    .andExpect(jsonPath("$.steps[1].status").value("SKIPPED"));
        } finally {
            cleanup(runId);
        }
    }

    /**
     * 测试3：非法计划
     * 使用不存在的工具，POST 返回 400 INVALID_PLAN，不进入执行链路。
     */
    @Test
    void rejectsInvalidPlanThroughHttp() throws Exception {
        PlanSpec plan = new PlanSpec("rest invalid", List.of(
                new StepSpec("s1", "missing", Map.of(), List.of())));

        mockMvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("invalid", plan)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLAN"));
    }

    /**
     * 测试4：运行期错误
     * 路径在白名单内但文件不存在：计划合法，POST 返回 201 + FAILED，
     * GET 查回 FAILED_FINAL 和运行期错误信息，而不是 400。
     */
    @Test
    void returnsRuntimeFailureForMissingWhitelistedFile() throws Exception {
        PlanSpec plan = new PlanSpec("read missing demo file", List.of(
                new StepSpec("s1", "file_reader",
                        Map.of("path", "data/demo/p1-5c-missing.txt"), List.of())));

        String runId = null;
        try {
            MvcResult created = mockMvc.perform(post("/api/runs")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(request("read missing demo file", plan)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andReturn();

            runId = readRunId(created);

            MvcResult detail = mockMvc.perform(get("/api/runs/{runId}", runId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andExpect(jsonPath("$.steps[0].status").value("FAILED_FINAL"))
                    .andReturn();

            // 运行期错误来自工具执行，消息应说明读取失败
            assertThat(detail.getResponse().getContentAsString())
                    .contains("读取文件失败");
        } finally {
            cleanup(runId);
        }
    }

    /**
     * 测试5：计划期拒绝
     * 路径穿越在任何 run 创建之前就被 L3 拒绝，返回 400 INVALID_PLAN，
     * 数据库不产生 workflow_run 记录。
     */
    @Test
    void rejectsPathEscapeBeforeCreatingRun() throws Exception {
        PlanSpec plan = new PlanSpec("path escape", List.of(
                new StepSpec("s1", "writer",
                        Map.of("path", "runs/../secret.json", "content", "never"),
                        List.of())));

        mockMvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("path escape acceptance", plan)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLAN"));

        assertThat(jdbcClient.sql(
                        "SELECT COUNT(*) FROM workflow_run WHERE prompt = ?")
                .param("path escape acceptance")
                .query(Integer.class)
                .single()).isZero();
    }

    private String request(String goal, PlanSpec plan) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "goal", goal,
                "plan", plan));
    }

    private String readRunId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("runId")
                .asString();
    }

    private void cleanup(String runId) throws Exception {
        Files.deleteIfExists(OUTPUT);
        if (runId != null) {
            jdbcClient.sql("DELETE FROM workflow_run WHERE run_id = ?")
                    .param(runId)
                    .update();
        }
    }
}
