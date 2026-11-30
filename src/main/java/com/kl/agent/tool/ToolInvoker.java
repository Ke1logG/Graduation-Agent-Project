package com.kl.agent.tool;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 工具调用器：负责截止时间、异常包装和耗时统计。
 *
 * <p>工具本身仍然只实现 {@link Tool#execute(Map)}；调度、重试和结果持久化不在这里。
 * 超时是上层截止时间，阻塞调用能否真正中断取决于工具实现；JDBC 工具还需单独设置查询超时。</p>
 */
public final class ToolInvoker {

    private final Duration defaultTimeout;

    //要求传一个默认超时时间
    public ToolInvoker(Duration defaultTimeout) {
        this.defaultTimeout = requirePositive(defaultTimeout, "defaultTimeout");
    }

    /**
     * 重载设计，如果调用方不想每次都传超时时间，就可以直接调用这个方法直接用默认超时时间
     */
    public ToolResult invoke(Tool tool, Map<String, Object> args) {
        return invoke(tool, args, defaultTimeout);
    }

    /**
     * 在独立虚拟线程中执行工具，主线程等待结果或超时。
     */
    public ToolResult invoke(Tool tool, Map<String, Object> args, Duration timeout) {
        //参数校验
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(args, "args");
        requirePositive(timeout, "timeout");

        //记录起始时间
        long startNanos = System.nanoTime();

        //把执行工具封装成FutureTask对象，方便之后主线程操作虚拟线程，同时还方便拿到返回值，暂停等操作
        FutureTask<Object> task = new FutureTask<>(() -> tool.execute(args));

        //启动虚拟线程
        Thread worker = Thread.ofVirtual()
                .name("tool-" + tool.name())
                .start(task);

        //主线程阻塞等待结果返回，直到返回结果或者到超时时间
        try {
            Object output = task.get(Math.max(1, timeout.toMillis()), TimeUnit.MILLISECONDS);
            //返回封装好的结果和耗时
            return ToolResult.success(output, elapsedMs(startNanos));

        //如果在规定时间内没执行完，抛出超时异常
        } catch (TimeoutException e) {
            //尝试中断线程两次（上游放弃）
            task.cancel(true);
            worker.interrupt();
            return ToolResult.failure(
                    ToolErrorType.TIMEOUT,
                    "工具执行超时: " + tool.name(),
                    elapsedMs(startNanos)
            );
        //工具本身出错，抛出对应异常
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return ToolResult.failure(
                    ToolErrorType.EXECUTION_ERROR,
                    "工具执行失败: " + tool.name() + ": " + cause.getMessage(),
                    elapsedMs(startNanos)
            );
        //主线程中断，设置中断的位置并抛出异常
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            task.cancel(true);
            return ToolResult.failure(
                    ToolErrorType.INTERRUPTED,
                    "工具调用被中断: " + tool.name(),
                    elapsedMs(startNanos)
            );
        }
    }

    private static Duration requirePositive(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " 必须大于 0");
        }
        return value;
    }

    /**
     * 统一用纳秒差值计算毫秒耗时，避免依赖系统时钟跳变。
     */
    private static long elapsedMs(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }
}
