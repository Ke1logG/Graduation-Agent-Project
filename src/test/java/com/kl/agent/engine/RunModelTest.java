package com.kl.agent.engine;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

/**
 * 运行模型契约测试：plan_json 在 schema 中允许为 NULL，
 * 对应 CREATED/PLANNING/规划失败等还没有合法计划的运行状态。
 */
class RunModelTest {

    /**
     * 测试1：RunStart 和 RunDetail 的 plan 允许为空
     */
    @Test
    void allowsNullPlanForPrePlanningStates() {
        RunStart start = new RunStart(
                "run-1", "trace-1", "find anime", "LLM",
                RunStatus.CREATED, null);
        assertThat(start.plan()).isNull();

        LocalDateTime now = LocalDateTime.now();
        RunDetail detail = new RunDetail(
                "run-1", "trace-1", "find anime", "LLM",
                RunStatus.FAILED, null, null, "规划失败",
                now, now, List.of());
        assertThat(detail.plan()).isNull();
    }
}
