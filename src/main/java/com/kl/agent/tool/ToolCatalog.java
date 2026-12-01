package com.kl.agent.tool;

import java.util.List;
import java.util.Optional;

/**
 * 工具目录：规划器和校验器共享的唯一工具定义来源。
 */
@FunctionalInterface
public interface ToolCatalog {

    /**
     * 返回全部工具定义，顺序应稳定，便于生成可重复的提示词。
     */
    List<ToolDefinition> definitions();

    /**
     * 按名称查找工具定义；名称不存在时返回空。
     */
    default Optional<ToolDefinition> find(String toolName) {
        if (toolName == null) {
            return Optional.empty();
        }
        return definitions().stream()
                .filter(definition -> definition.name().equals(toolName))
                .findFirst();
    }

    /**
     * 只取参数契约，供 PlanValidator 做 L1 校验。
     */
    default Optional<ToolSchema> findSchema(String toolName) {
        return find(toolName).map(ToolDefinition::schema);
    }
}
