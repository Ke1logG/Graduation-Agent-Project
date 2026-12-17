package com.kl.agent.plan;

import tools.jackson.databind.ObjectMapper;

import java.util.Objects;

/**
 * 把 LLM / 测试夹具返回的原始文本转换为 {@link PlanSpec}。
 *
 * <p>只负责 L0：去掉 Markdown 围栏和前后说明，截取最外层 JSON，再做反序列化。
 * 结构、工具、依赖图等合法性由 {@link PlanValidator} 检查。</p>
 */
public final class PlanParser {

    private final ObjectMapper objectMapper;

    public PlanParser(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    /**
     * 解析原始文本；空文本、非 JSON 或字段类型不匹配时抛出 {@link PlanParseException}。
     */
    public PlanSpec parse(String raw) {
        String json = extractJson(raw);
        try {
            return objectMapper.readValue(json, PlanSpec.class);
        } catch (Exception e) {
            throw new PlanParseException("计划不是合法 JSON 或结构不匹配: " + e.getMessage(), e);
        }
    }

    /**
     * 容忍模型返回 Markdown 围栏或前后说明；从第一个 '{' 起按括号配平截取最外层 JSON，
     * 扫描时跳过字符串内部的括号和转义字符，避免把 JSON 后面的说明也截进来。
     */
    String extractJson(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new PlanParseException("计划文本为空");
        }

        String text = raw.trim();

        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd >= 0) {
                text = text.substring(firstLineEnd + 1);
            }
            int closing = text.lastIndexOf("```");
            if (closing >= 0) {
                text = text.substring(0, closing);
            }
        }

        int start = text.indexOf('{');
        if (start < 0) {
            throw new PlanParseException("响应中没有完整的 JSON 对象");
        }

        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }
            if (ch == '"') {
                inString = true;
            } else if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return text.substring(start, i + 1).trim();
                }
            }
        }

        throw new PlanParseException("响应中没有完整的 JSON 对象");
    }
}
