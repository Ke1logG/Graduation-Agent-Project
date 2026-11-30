package com.kl.agent.tool;

/**
 * 工具调用失败的类型；用于后续错误分类、重试策略和运行记录。
 */
public enum ToolErrorType {

    /** 超过调用方给定的截止时间。 */
    TIMEOUT,

    /** 工具执行时抛出异常。 */
    EXECUTION_ERROR,

    /** 调用线程被中断。 */
    INTERRUPTED
}
