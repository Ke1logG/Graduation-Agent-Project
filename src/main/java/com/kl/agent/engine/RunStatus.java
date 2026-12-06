package com.kl.agent.engine;

/**
 * workflow_run.status 的取值。
 */
public enum RunStatus {
    //运行记录已创建，尚未开始规划。 
    CREATED,

    // 正在请求规划器生成计划。
    PLANNING,

    // 正在校验计划。 
    VALIDATING,

    // 正在执行步骤。 
    EXECUTING,

    // 进程重启后正在恢复未完成的运行。 
    RECOVERING,

    // 所有步骤成功完成。
    SUCCEEDED,

    // 运行失败。
    FAILED,

    // 任务信息不足，需要用户澄清。 
    NEEDS_CLARIFICATION,

    // 任务在当前数据或工具能力下不可行。 
    INFEASIBLE,

    // 超出步数或成本预算而终止。 
    ABORTED_BUDGET
}
