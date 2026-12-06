package com.kl.agent.engine;

/**
 * 步骤执行状态。
 */
public enum StepStatus {
    /** 步骤执行成功。 */
    SUCCEEDED,
    /** 步骤执行失败。 */
    FAILED,
    /** 步骤因上游失败或 fail-fast 策略未执行。 */
    SKIPPED
}
