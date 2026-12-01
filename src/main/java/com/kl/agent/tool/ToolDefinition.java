package com.kl.agent.tool;

import java.util.Objects;

/**
 * 工具定义：给规划器和校验器共用的工具元数据。
 *
 * @param name        工具名，必须与 {@link ToolSchema#name()} 一致
 * @param description 面向规划模型的工具说明
 * @param schema      参数类型和必填项
 */
public record ToolDefinition(
        String name,
        String description,
        ToolSchema schema
) {

    public ToolDefinition {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("工具名不能为空");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("工具描述不能为空: " + name);
        }
        schema = Objects.requireNonNull(schema, "schema");
        if (!name.equals(schema.name())) {
            throw new IllegalArgumentException(
                    "工具名与 schema 不一致: " + name + " != " + schema.name());
        }
    }
}
