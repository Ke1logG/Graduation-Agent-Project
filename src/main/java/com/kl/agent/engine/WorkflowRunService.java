package com.kl.agent.engine;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.kl.agent.llm.LlmClientException;
import com.kl.agent.llm.LlmResponse;
import com.kl.agent.llm.Planner;
import com.kl.agent.llm.PlanningResult;
import com.kl.agent.plan.PlanParseException;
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
    private static final String LLM_PLANNER_MODE = "LLM";
    private static final String LLM_CALL_SUCCEEDED = "SUCCEEDED";
    private static final String LLM_CALL_FAILED = "FAILED";
    private static final int FIRST_CALL_SEQ = 1;

    private final RunRepository runRepository;
    private final PlanValidator planValidator;
    private final ParallelExecutor executor;
    private final Planner planner;
    private final LlmCallRepository llmCallRepository;

    public WorkflowRunService(RunRepository runRepository,
                              PlanValidator planValidator,
                              ParallelExecutor executor,
                              Planner planner,
                              LlmCallRepository llmCallRepository) {
        this.runRepository = runRepository;
        this.planValidator = planValidator;
        this.executor = executor;
        this.planner = planner;
        this.llmCallRepository = llmCallRepository;
    }

    //便捷入口：调用方已经有现成计划时用。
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

        //校验器校验计划，不合法报错中断。
        ValidationResult validation = planValidator.validate(plan);
        if (!validation.isValid()) {
            throw new InvalidPlanException(validation.errors());
        }

        String runId = UUID.randomUUID().toString();
        String traceId = UUID.randomUUID().toString();

        //立刻落一条运行记录，状态直接是 EXECUTING，并带上已经确定的计划
        runRepository.createRun(new RunStart(
                runId, traceId, prompt, plannerMode,
                RunStatus.EXECUTING, plan));

        return executePersistedRun(runId, plan);
    }

    /**
     * 由 LLM 规划并执行一次运行：先落 PLANNING，再调用模型并记录 llm_call，
     * 计划通过校验后写入 run 并进入执行。
     */
    public RunDetail executeFromGoal(String goal) {
        if (goal == null || goal.isBlank()) {
            throw new IllegalArgumentException("goal 不能为空");
        }

        String runId = UUID.randomUUID().toString();
        String traceId = UUID.randomUUID().toString();

        // 先落 PLANNING 记录，满足 llm_call 对 workflow_run 的外键，也保留规划阶段轨迹
        runRepository.createRun(new RunStart(
                runId, traceId, goal, LLM_PLANNER_MODE,
                RunStatus.PLANNING, null));

        long startNanos = System.nanoTime();
        PlanningResult planning;
        try {
            planning = planner.plan(goal);
        } catch (RuntimeException e) {
            // 模型调用或解析失败：记录失败的 llm_call，并把 run 收口为 FAILED
            long latencyMs = elapsedMs(startNanos);
            String errorMessage = errorMessage(e);
            saveLlmCall(runId, goal, null, latencyMs,
                    LLM_CALL_FAILED, errorClass(e), errorMessage);
            runRepository.finishRun(runId, RunStatus.FAILED, null, errorMessage);
            return findRunOrThrow(runId);
        }

        long latencyMs = elapsedMs(startNanos);
        LlmResponse response = planning.response();
        String requestText = planning.requestText() == null
                ? goal
                : planning.requestText();
        saveLlmCall(runId, requestText, response, latencyMs,
                LLM_CALL_SUCCEEDED, null, null);

        PlanSpec plan = planning.plan();
        ValidationResult validation = planValidator.validate(plan);
        if (!validation.isValid()) {
            // 模型调用成功但计划不合法：保留 llm_call，run 失败且不创建步骤
            String errorMessage = new InvalidPlanException(validation.errors()).getMessage();
            runRepository.finishRun(runId, RunStatus.FAILED, null, errorMessage);
            return findRunOrThrow(runId);
        }

        runRepository.markExecuting(runId, plan);
        return executePersistedRun(runId, plan);
    }

    /**
     * 写入一次 PLAN 类型的模型调用记录。
     */
    private void saveLlmCall(String runId,
                             String requestText,
                             LlmResponse response,
                             long latencyMs,
                             String status,
                             String errorClass,
                             String errorMessage) {
        llmCallRepository.insert(new LlmCall(
                runId,
                FIRST_CALL_SEQ,
                LlmCallPurpose.PLAN,
                requestText,
                response == null ? null : response.text(),
                response == null ? null : response.model(),
                null,
                null,
                response == null ? null : response.promptTokens(),
                response == null ? null : response.completionTokens(),
                null,
                latencyMs,
                status,
                errorClass,
                errorMessage));
    }

    /**
     * 对已创建、计划已确定并校验通过的 run 执行 DAG 并落库步骤结果。
     */
    private RunDetail executePersistedRun(String runId, PlanSpec plan) {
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
            errorMessage = errorMessage(e);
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

        return findRunOrThrow(runId);
    }

    private RunDetail findRunOrThrow(String runId) {
        return runRepository.findRun(runId)
                .orElseThrow(() -> new IllegalStateException(
                        "运行记录写入后查询不到: " + runId));
    }

    private static long elapsedMs(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private static String errorMessage(Throwable e) {
        return e.getMessage() == null
                ? e.getClass().getSimpleName()
                : e.getMessage();
    }

    private static String errorClass(RuntimeException e) {
        if (e instanceof LlmClientException) {
            return "LLM_CLIENT_ERROR";
        }
        if (e instanceof PlanParseException) {
            return "PLAN_PARSE_ERROR";
        }
        return e.getClass().getSimpleName();
    }
}
