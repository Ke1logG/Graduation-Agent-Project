package com.kl.agent.engine;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.PlanValidator;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.plan.ValidationResult;

/**
 * 运行服务：校验计划、创建运行记录、执行 DAG、落库步骤结果。
 *
 * <p>P1 只写最终步骤状态；执行中的 RUNNING、lease 和 heartbeat 留给 P3。</p>
 */
public final class WorkflowRunService {

    private static final String DEFAULT_PLANNER_MODE = "SCRIPTED";

    private final RunRepository runRepository;
    private final PlanValidator planValidator;
    private final ParallelExecutor executor;

    public WorkflowRunService(RunRepository runRepository,
                              PlanValidator planValidator,
                              ParallelExecutor executor) {
        this.runRepository = runRepository;
        this.planValidator = planValidator;
        this.executor = executor;
    }

    public RunDetail execute(String prompt, PlanSpec plan) {
        return execute(prompt, plan, DEFAULT_PLANNER_MODE);
    }

    /**
     * 查询一次运行的完整详情。
     */
    public Optional<RunDetail> findRun(String runId) {
        if (runId == null || runId.isBlank()) {
            return Optional.empty();
        }
        return runRepository.findRun(runId);
    }

    /**
     * 创建并执行一次运行。
     *
     * <p>计划不合法时抛 InvalidPlanException，不创建运行记录。</p>
     */
    public RunDetail execute(String prompt, PlanSpec plan, String plannerMode) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("prompt 不能为空");
        }
        if (plan == null) {
            throw new IllegalArgumentException("plan 不能为空");
        }
        if (plannerMode == null || plannerMode.isBlank()) {
            throw new IllegalArgumentException("plannerMode 不能为空");
        }

        ValidationResult validation = planValidator.validate(plan);
        if (!validation.isValid()) {
            throw new InvalidPlanException(validation.errors());
        }

        String runId = UUID.randomUUID().toString();
        String traceId = UUID.randomUUID().toString();

        runRepository.createRun(new RunStart(
                runId, traceId, prompt, plannerMode,
                RunStatus.EXECUTING, plan));

        boolean failed = false;
        Object finalOutput = null;
        String errorMessage = null;
        Set<String> persistedSteps = new HashSet<>();

        try {
            runRepository.insertPlanSteps(runId, plan);

            ExecutionResult result = executor.execute(plan);
            for (StepResult stepResult : result.steps()) {
                runRepository.updateStepResult(runId, stepResult);
                persistedSteps.add(stepResult.stepId());
            }
            finalOutput = result.outputs();
            errorMessage = result.errorMessage();
            failed = !result.success();
        } catch (RuntimeException e) {
            // 执行前/执行中的未预期异常也要收口为 FAILED，不能把 run 留在 EXECUTING
            failed = true;
            errorMessage = e.getMessage() == null
                    ? e.getClass().getSimpleName()
                    : e.getMessage();
        }

        // 兜底：没有拿到执行结果的步骤统一标为 SKIPPED，避免 step_run 残留 PENDING
        for (StepSpec step : plan.steps()) {
            if (!persistedSteps.contains(step.id())) {
                try {
                    runRepository.updateStepResult(
                            runId, StepResult.skipped(step.id()));
                } catch (RuntimeException ignored) {
                    // 仓储本身不可用时继续尝试收口 run
                }
            }
        }

        RunStatus finalStatus = failed ? RunStatus.FAILED : RunStatus.SUCCEEDED;
        runRepository.finishRun(runId, finalStatus, finalOutput, errorMessage);

        return runRepository.findRun(runId)
                .orElseThrow(() -> new IllegalStateException(
                        "运行记录写入后查询不到: " + runId));
    }
}
