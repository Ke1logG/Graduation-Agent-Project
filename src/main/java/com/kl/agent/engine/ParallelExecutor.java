package com.kl.agent.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;

/**
 * DAG 并行执行器：按依赖关系调度步骤，用固定线程池并行执行。
 *
 * <p>失败策略是先 fail-fast：不再提交新的步骤，等待已在执行的步骤结束，
 * 未开始的步骤标记为 SKIPPED。结果最终按计划声明顺序整理。</p>
 */
public final class ParallelExecutor {

    private static final int DEFAULT_PARALLELISM = 4;// 默认 4 个并发线程

    private final StepRunner stepRunner;
    private final int parallelism;

    public ParallelExecutor(StepRunner stepRunner) {
        this(stepRunner, DEFAULT_PARALLELISM);
    }

    public ParallelExecutor(StepRunner stepRunner, int parallelism) {
        this.stepRunner = Objects.requireNonNull(stepRunner, "stepRunner");
        //校验并发数必须大于0
        if (parallelism < 1) {
            throw new IllegalArgumentException("parallelism 必须大于 0");
        }
        this.parallelism = parallelism;
    }

    /**
     * 执行计划；前置条件是计划已通过 PlanValidator 校验。
     * 结构非法的计划不会在这里重复校验，若 PlanSpec 为空/无步骤则直接返回失败。
     */
    public ExecutionResult execute(PlanSpec plan) {
        if (plan == null || plan.steps() == null || plan.steps().isEmpty()) {
            return ExecutionResult.failure(List.of(), Map.of(), "计划为空或没有步骤");
        }

        //得到计划图
        StepGraph graph;
        try {
            graph = StepGraph.from(plan);
        } catch (IllegalArgumentException e) {
            return ExecutionResult.failure(List.of(), Map.of(), e.getMessage());// 图纸有错（如死循环），捕获后直接返回，不开线程池
        }

        DagScheduler scheduler = new DagScheduler(graph);// 状态机调度器
        Map<String, Object> outputs = new LinkedHashMap<>();// 存放已成功步骤的输出，供后续步骤引用
        Map<String, StepResult> resultsById = new LinkedHashMap<>();// 存放所有步骤的结果
        Map<Future<StepResult>, String> stepIdByFuture = new HashMap<>(); // 建立 Future 到 步骤ID 的映射

        ExecutorService pool = Executors.newFixedThreadPool(parallelism);// 固定大小的线程池
        //CompletionService 维护了一个内部队列。
        //不管任务是谁先完成的，只要完成了，就立刻把结果塞进队列。
        //主线程调用 completion.take() 总能最快拿到已经完成的任务，完美契合并行调度。
        ExecutorCompletionService<StepResult> completion =
                new ExecutorCompletionService<>(pool);

        int inFlight = 0;
        boolean failed = false;
        String runError = null;

        try {
            while (true) {
                //只在没有失败且有空闲线程时提交新步骤
                while (!failed && inFlight < parallelism) {
                    Optional<StepSpec> maybeStep = scheduler.nextReady();
                    // 当前没有就绪的任务了，跳出，去等结果
                    if (maybeStep.isEmpty()) {
                        break;
                    }

                    StepSpec step = maybeStep.get();
                    //快照已完成输出，工作线程只读，避免并发读写同一个 Map
                    Map<String, Object> outputsSnapshot =
                            Collections.unmodifiableMap(new LinkedHashMap<>(outputs));
                    //主线程发布任务，让子线程拿快照去执行run方法，同时记录凭证（工牌），方便之后找到
                    Future<StepResult> future = completion.submit(
                            () -> stepRunner.run(step, outputsSnapshot));
                    //把步骤id和凭证对应，方便快速找到是哪个线程完成了哪个步骤
                    stepIdByFuture.put(future, step.id());
                    //并发数+1
                    inFlight++;
                }

                // 没在跑的，也没有新任务，说明全干完了（或彻底卡死），退出
                if (inFlight == 0) {
                    break;
                }

                // 阻塞等待，哪个任务先跑完就拿哪个
                Future<StepResult> future = completion.take();
                //拿到完成的凭证（future）后，去记录里找是哪个步骤，并删除（处理完了）
                String stepId = stepIdByFuture.remove(future);
                StepResult result;
                try {
                    //获取任务的返回值
                    result = future.get();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    result = StepResult.failure(
                            stepId, "并行任务异常: " + errorMessage(cause), 0);
                }
                //并发数减1
                inFlight--;

                //记录结果
                resultsById.put(stepId, result);
                if (result.success()) {
                    outputs.put(stepId, result.output());
                    scheduler.complete(stepId);
                } else {
                    failed = true;
                    runError = result.errorMessage();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            runError = "并行执行被中断";
            failed = true;
        } finally {
            pool.shutdownNow();
        }

        List<StepResult> ordered = new ArrayList<>();
        String firstFailure = null;
        //按照最初的计划顺序找结果
        for (String stepId : graph.stepIds()) {
            StepResult result = resultsById.get(stepId);
            // 2. 找不到？说明前序执行失败，这个步骤被跳过了
            if (result == null) {
                result = StepResult.skipped(stepId);
            }
            ordered.add(result);
            //记录遇到的第一个失败信息
            if (firstFailure == null && result.status() == StepStatus.FAILED) {
                firstFailure = result.errorMessage();
            }
        }

        if (firstFailure == null) {
            firstFailure = runError;
        }
        if (firstFailure != null || ordered.stream().anyMatch(result -> !result.success())) {
            String message = firstFailure == null ? "存在未成功步骤" : firstFailure;
            return ExecutionResult.failure(ordered, outputs, message);
        }
        return ExecutionResult.success(ordered, outputs);
    }

    private static String errorMessage(Throwable error) {
        return error.getMessage() == null
                ? error.getClass().getSimpleName()
                : error.getMessage();
    }
}
