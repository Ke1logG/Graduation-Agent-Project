package com.kl.agent.engine;

import java.util.Optional;

import com.kl.agent.plan.PlanSpec;

/**
 * 运行记录仓储：P1 只写 workflow_run 和 step_run。
 */
public interface RunRepository {

    void createRun(RunStart run);

    /**
     * 规划完成后写入结构化计划，并把 run 状态从 PLANNING 推进到 EXECUTING。
     */
    void markExecuting(String runId, PlanSpec plan);

    void insertPlanSteps(String runId, PlanSpec plan);

    void updateStepResult(String runId, StepResult result);

    void finishRun(String runId,
                   RunStatus status,
                   Object finalOutput,
                   String errorMessage);

    Optional<RunDetail> findRun(String runId);
}
