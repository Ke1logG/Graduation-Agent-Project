package com.kl.agent.web;

import com.kl.agent.engine.RunStatus;

/**
 * 创建运行的响应。
 */
public record CreateRunResponse(
        String runId,
        RunStatus status
) {
}
