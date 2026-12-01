package com.kl.agent.engine;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.plan.PlanSpec;
import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;
import com.kl.agent.tool.ToolResult;

/**
 * 最小顺序执行器。
 *
 * <p>按计划声明顺序执行步骤；某一步失败时立即停止，不重试、不补偿、不持久化。
 * 参数中的 {@code $sN.xxx} 引用会在调用工具前解析成前置步骤的输出。</p>
 */
public final class SequentialExecutor {

    /**
     * 默认单次工具调用超时时间；后续由配置或工具定义覆盖。
     */
    private static final Duration DEFAULT_TOOL_TIMEOUT = Duration.ofSeconds(30);

    /**
     * 注入工具表
     */
    private final ToolRegistry toolRegistry;

    /**
     * 统一负责超时、异常包装和耗时统计。
     */
    private final ToolInvoker toolInvoker;

    /**
     * 参数引用解析器，无状态，可复用。
     */
    private final ReferenceResolver referenceResolver = new ReferenceResolver();

    //构造方法1：只用传toolRegistry，自动用默认的超时时间
    public SequentialExecutor(ToolRegistry toolRegistry) {
        this(toolRegistry, new ToolInvoker(DEFAULT_TOOL_TIMEOUT));
    }

    //构造方法2：传toolRegistry和toolInvoker，自定义超时时间等细节并判空
    public SequentialExecutor(ToolRegistry toolRegistry, ToolInvoker toolInvoker) {
        this.toolRegistry = Objects.requireNonNull(toolRegistry, "toolRegistry");
        this.toolInvoker = Objects.requireNonNull(toolInvoker, "toolInvoker");
    }

    /**
     * 传入计划，不合法直接返回
     */
    public ExecutionResult execute(PlanSpec plan) {
        if (plan == null || plan.steps() == null || plan.steps().isEmpty()) {
            return ExecutionResult.failure(List.of(), Map.of(), "计划为空或没有步骤");
        }

        Map<String, Object> outputs = new LinkedHashMap<>();
        List<StepResult> stepResults = new ArrayList<>();

        //遍历步骤，校验步骤前置依赖完成，工具存在
        for (StepSpec step : plan.steps()) {
            try {
                checkDependencies(step, outputs);
                Tool tool = toolRegistry.find(step.tool())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "工具不存在: " + step.tool()));

                //先把 $sN.xxx 引用解析成前置步骤输出，再通过统一调用器执行
                Map<String, Object> args =
                        referenceResolver.resolveArgs(step.args(), outputs);
                //用toolInvoker拿到工具执行情况
                ToolResult toolResult = toolInvoker.invoke(tool, args);
                //工具执行中出错直接fail-fast
                if (!toolResult.success()) {
                    String message = toolResult.errorMessage();
                    stepResults.add(StepResult.failure(step.id(), message));
                    return ExecutionResult.failure(stepResults, outputs, message);
                }

                //成功则记录单步计划结果
                Object output = toolResult.output();
                outputs.put(step.id(), output);
                stepResults.add(StepResult.success(step.id(), output));
            //发现异常，记录异常信息并整体失败
            } catch (RuntimeException e) {
                String message = e.getMessage() == null
                        ? e.getClass().getSimpleName()
                        : e.getMessage();
                stepResults.add(StepResult.failure(step.id(), message));
                return ExecutionResult.failure(stepResults, outputs, message);
            }
        }

        //返回封装好的整体执行结果
        return ExecutionResult.success(stepResults, outputs);
    }

    /**
     * 顺序执行要求依赖步骤已经成功执行；依赖未完成时直接失败。
     */
    private void checkDependencies(StepSpec step, Map<String, Object> outputs) {
        if (step.dependsOn() == null) {
            return;
        }
        for (String dependency : step.dependsOn()) {
            if (!outputs.containsKey(dependency)) {
                throw new IllegalStateException("依赖步骤未完成: " + dependency);
            }
        }
    }
}
