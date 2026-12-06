package com.kl.agent.engine;

/**
 * step_run.status 的取值。
 */
public enum StepRunStatus {
    // 已写入步骤账本，等待依赖完成。 
    PENDING,

    // 依赖已满足，可以调度。 
    READY,

    // 已被调度器派发，正在执行。 
    RUNNING,

    // 步骤成功完成。 
    SUCCEEDED,

    // 失败但可重试，等待下一次尝试。 
    FAILED_RETRYABLE,

    // 失败且不再重试，最终失败。 
    FAILED_FINAL,

    // 因上游失败或 fail-fast 策略未执行。 
    SKIPPED,

    // 已执行补偿，副作用被撤销。 
    COMPENSATED
}
