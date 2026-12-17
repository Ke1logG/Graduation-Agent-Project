package com.kl.agent.engine;

import java.util.List;

/**
 * LLM 调用记录仓储：写入 llm_call，按 run_id 查询调用历史。
 */
public interface LlmCallRepository {

    /**
     * 写入一次模型调用；调用前必须已存在对应的 workflow_run。
     */
    void insert(LlmCall call);

    /**
     * 按调用顺序返回某个 run 的全部模型调用。
     */
    List<LlmCall> findByRunId(String runId);
}
