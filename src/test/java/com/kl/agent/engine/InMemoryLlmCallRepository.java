package com.kl.agent.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 测试用内存 llm_call 仓储，不访问 MySQL。
 */
final class InMemoryLlmCallRepository implements LlmCallRepository {

    private final List<LlmCall> calls = new ArrayList<>();

    @Override
    public void insert(LlmCall call) {
        calls.add(call);
    }

    @Override
    public List<LlmCall> findByRunId(String runId) {
        if (runId == null || runId.isBlank()) {
            return List.of();
        }
        return calls.stream()
                .filter(call -> runId.equals(call.runId()))
                .sorted(Comparator.comparingInt(LlmCall::callSeq))
                .toList();
    }

    List<LlmCall> all() {
        return List.copyOf(calls);
    }
}
