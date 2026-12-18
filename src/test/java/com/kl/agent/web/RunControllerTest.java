package com.kl.agent.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kl.agent.engine.InvalidPlanException;
import com.kl.agent.engine.RunDetail;
import com.kl.agent.engine.RunStatus;
import com.kl.agent.engine.StepRunStatus;
import com.kl.agent.engine.StepTrace;
import com.kl.agent.engine.WorkflowRunService;
import com.kl.agent.plan.PlanError;
import com.kl.agent.plan.PlanErrorCode;
import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

@WebMvcTest(RunController.class)
class RunControllerTest {

    private static final String PLAN_JSON = """
            {
              "goal": "calculate",
              "steps": [
                {
                  "id": "s1",
                  "tool": "calculator",
                  "args": {"expression": "1 + 1"},
                  "dependsOn": []
                }
              ]
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkflowRunService runService;

    /**
     * 测试1：POST 成功返回 201、Location 和 runId
     */
    @Test
    void createsRun() throws Exception {
        when(runService.execute(eq("calculate"), any(PlanSpec.class)))
                .thenReturn(detail());

        mockMvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"goal":"calculate","plan":%s}
                                """.formatted(PLAN_JSON)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/runs/run-1"))
                .andExpect(jsonPath("$.runId").value("run-1"))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    /**
     * 测试2：GET 已存在的 run 返回完整详情
     */
    @Test
    void getsRunDetail() throws Exception {
        when(runService.findRun("run-1")).thenReturn(Optional.of(detail()));

        mockMvc.perform(get("/api/runs/run-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value("run-1"))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.steps[0].stepId").value("s1"));
    }

    /**
     * 测试3：GET 不存在的 run 返回 404
     */
    @Test
    void returnsNotFoundForUnknownRun() throws Exception {
        when(runService.findRun("missing")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/runs/missing"))
                .andExpect(status().isNotFound());
    }

    /**
     * 测试4：非法计划返回 400 INVALID_PLAN
     */
    @Test
    void rejectsInvalidPlan() throws Exception {
        when(runService.execute(anyString(), any(PlanSpec.class)))
                .thenThrow(new InvalidPlanException(List.of(
                        new PlanError(PlanErrorCode.UNKNOWN_TOOL, "s1", "未注册的工具"))));

        mockMvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"goal":"bad","plan":%s}
                                """.formatted(PLAN_JSON)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLAN"))
                .andExpect(jsonPath("$.details[0].code").value("UNKNOWN_TOOL"));
    }

    /**
     * 测试5：空 goal 在进入 service 前被校验拒绝
     */
    @Test
    void rejectsBlankGoalBeforeService() throws Exception {
        mockMvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"goal":"  ","plan":%s}
                                """.formatted(PLAN_JSON)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(runService, never()).execute(anyString(), any(PlanSpec.class));
    }

    /**
     * 测试6：POST /api/runs/from-goal 由 LLM 规划并执行，返回 201 和 runId
     */
    @Test
    void createsRunFromGoal() throws Exception {
        when(runService.executeFromGoal("calculate from goal")).thenReturn(detail());

        mockMvc.perform(post("/api/runs/from-goal")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goal\":\"calculate from goal\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/runs/run-1"))
                .andExpect(jsonPath("$.runId").value("run-1"))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    /**
     * 测试7：from-goal 的空 goal 在进入 service 前被校验拒绝
     */
    @Test
    void rejectsBlankGoalForFromGoalEndpoint() throws Exception {
        mockMvc.perform(post("/api/runs/from-goal")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goal\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(runService, never()).executeFromGoal(anyString());
    }

    /**
     * 测试8：只读静态详情页可以通过根路径访问，并包含关键展示区域
     */
    @Test
    void servesReadOnlyRunDetailPage() throws Exception {
        MvcResult result = mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andReturn();

        // MockMvc 默认按 ISO-8859-1 解析静态 html，这里显式按 UTF-8 解码
        String html = new String(
                result.getResponse().getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(html)
                .contains("运行详情")
                .contains("计划（plan）")
                .contains("步骤（steps）");
    }

    private RunDetail detail() {
        PlanSpec plan = new PlanSpec("calculate", List.of(
                new StepSpec("s1", "calculator",
                        Map.of("expression", "1 + 1"), List.of())));
        StepTrace step = new StepTrace(
                "s1", 1, "calculator",
                Map.of("expression", "1 + 1"), List.of(),
                StepRunStatus.SUCCEEDED,
                Map.of("value", 2), null, null, 5);
        LocalDateTime now = LocalDateTime.now();
        return new RunDetail(
                "run-1", "trace-1", "calculate", "SCRIPTED",
                RunStatus.SUCCEEDED, plan, Map.of("s1", Map.of("value", 2)),
                null, now, now, List.of(step));
    }
}
