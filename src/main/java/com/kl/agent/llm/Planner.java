package com.kl.agent.llm;

/**
 * 规划器抽象：把任务目标转换为结构化计划。
 *
 * <p>实现可以是脚本固定计划、真实 LLM，或后续的录制回放；执行器只依赖本接口。</p>
 */
@FunctionalInterface
public interface Planner {

    /**
     * 规划任务，返回结构化计划及模型调用元数据（供 llm_call 落库、成本计量和回放使用）。
     */
    PlanningResult plan(String goal);
}
