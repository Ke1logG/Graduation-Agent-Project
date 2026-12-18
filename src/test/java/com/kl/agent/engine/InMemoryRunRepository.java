package com.kl.agent.engine;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * 测试用内存运行仓储，不访问 MySQL。
 */
final class InMemoryRunRepository implements RunRepository {

    private RunStart start;
    private PlanSpec plan;
    private RunStatus status;
    private final Map<String, StepResult> results = new LinkedHashMap<>();
    private RunStatus finalStatus;
    private Object finalOutput;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;

    @Override
    public void createRun(RunStart run) {
        this.start = run;
        this.plan = run.plan();
        this.status = run.status();
        this.createdAt = LocalDateTime.now();
    }

    @Override
    public void markExecuting(String runId, PlanSpec plan) {
        if (start == null) {
            throw new IllegalStateException("run 尚未创建");
        }
        if (plan == null) {
            throw new IllegalArgumentException("plan 不能为空");
        }
        this.plan = plan;
        this.status = RunStatus.EXECUTING;
    }

    @Override
    public void insertPlanSteps(String runId, PlanSpec plan) {
        if (start == null) {
            throw new IllegalStateException("run 尚未创建");
        }
    }

    @Override
    public void updateStepResult(String runId, StepResult result) {
        results.put(result.stepId(), result);
    }

    @Override
    public void finishRun(String runId,
                          RunStatus status,
                          Object finalOutput,
                          String errorMessage) {
        this.finalStatus = status;
        this.finalOutput = finalOutput;
        this.errorMessage = errorMessage;
        this.finishedAt = LocalDateTime.now();
    }

    @Override
    public Optional<RunDetail> findRun(String runId) {
        if (start == null) {
            return Optional.empty();
        }

        List<StepTrace> steps = plan == null
                ? List.of()
                : plan.steps().stream()
                        .map(this::toTrace)
                        .toList();

        return Optional.of(new RunDetail(
                start.runId(),
                start.traceId(),
                start.prompt(),
                start.plannerMode(),
                finalStatus == null ? status : finalStatus,
                plan,
                finalOutput,
                errorMessage,
                createdAt,
                finishedAt,
                steps
        ));
    }

    private StepTrace toTrace(StepSpec step) {
        StepResult result = results.get(step.id());
        StepRunStatus status = result == null
                ? StepRunStatus.PENDING
                : switch (result.status()) {
                    case SUCCEEDED -> StepRunStatus.SUCCEEDED;
                    case FAILED -> StepRunStatus.FAILED_FINAL;
                    case SKIPPED -> StepRunStatus.SKIPPED;
                };

        return new StepTrace(
                step.id(),
                0,
                step.tool(),
                step.args(),
                step.dependsOn(),
                status,
                result == null ? null : result.output(),
                result == null || result.errorType() == null
                        ? null
                        : result.errorType().name(),
                result == null ? null : result.errorMessage(),
                result == null ? 0 : result.latencyMs()
        );
    }

    RunStart start() {
        return start;
    }

    Map<String, StepResult> results() {
        return Map.copyOf(results);
    }

    RunStatus finalStatus() {
        return finalStatus;
    }
}
