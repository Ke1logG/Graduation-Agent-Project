package com.kl.agent.engine;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.kl.agent.plan.StepSpec;
import com.kl.agent.tool.Tool;
import com.kl.agent.tool.ToolInvoker;
import com.kl.agent.tool.ToolRegistry;
import com.kl.agent.tool.ToolResult;

/**
 * 单步执行器：查找工具、解析参数引用、调用 ToolInvoker。
 *
 * <p>不负责 DAG 调度、依赖检查、重试或持久化；这些由外层执行器处理。</p>
 */
public final class StepRunner {

    private final ToolRegistry toolRegistry;
    private final ToolInvoker toolInvoker;
    private final ReferenceResolver referenceResolver = new ReferenceResolver();

    public StepRunner(ToolRegistry toolRegistry, ToolInvoker toolInvoker) {
        this.toolRegistry = Objects.requireNonNull(toolRegistry, "toolRegistry");
        this.toolInvoker = Objects.requireNonNull(toolInvoker, "toolInvoker");
    }

    /**
     * 执行一个步骤；工具不存在、引用失败和工具失败都转成 StepResult。
     */
    public StepResult run(StepSpec step, Map<String, Object> completedOutputs) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(completedOutputs, "completedOutputs");

        Optional<Tool> maybeTool = toolRegistry.find(step.tool());
        if (maybeTool.isEmpty()) {
            return StepResult.failure(step.id(), "工具不存在: " + step.tool());
        }

        try {
            Map<String, Object> args =
                    referenceResolver.resolveArgs(step.args(), completedOutputs);
            ToolResult toolResult = toolInvoker.invoke(maybeTool.get(), args);
            if (toolResult.success()) {
                return StepResult.success(step.id(), toolResult.output(), toolResult.latencyMs());
            }
            return StepResult.failure(
                    step.id(),
                    toolResult.errorType(),
                    toolResult.errorMessage(),
                    toolResult.latencyMs()
            );
        } catch (RuntimeException e) {
            String message = e.getMessage() == null
                    ? e.getClass().getSimpleName()
                    : e.getMessage();
            return StepResult.failure(step.id(), message);
        }
    }
}
