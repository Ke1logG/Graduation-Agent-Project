package com.kl.agent.llm;

import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.kl.agent.tool.ToolCatalog;
import com.kl.agent.tool.ToolDefinition;
import com.kl.agent.tool.ToolSchema;

/**
 * 生成规划器的系统提示词。
 *
 * <p>工具段从 {@link ToolCatalog} 生成，保证提示词和 PlanValidator 使用同一份契约；
 * 提示词只描述计划格式和工具，不包含执行逻辑。</p>
 */
public final class PlanPromptBuilder {

    private static final String HEADER = """
            你是工具编排引擎中的规划组件。
            只返回一个 JSON 对象，不要输出任何其他内容，不要使用 Markdown 代码围栏。

            JSON 结构（键名必须保持英文）：
            {
              "goal": "string",
              "steps": [
                {
                  "id": "s1",
                  "tool": "tool_name",
                  "args": {},
                  "dependsOn": []
                }
              ]
            }

            可用工具：
            """;

    private static final String RULES = """
            规则：
            - goal 必须复述用户任务。
            - 每个步骤的 id 必须唯一，建议使用 s1、s2、s3。
            - dependsOn 只能包含前面已经声明的步骤 id。
            - 只能使用上面列出的工具，参数名和类型必须与工具定义一致。
            - 引用前面步骤的结果时，使用 "$s1.items" 或 "$s1.items[0].score" 这种字符串。
            - 步骤数不能超过 20。
            - 不要编造工具，不要把工具调用写成自然语言。
            """;

    private final ToolCatalog toolCatalog;

    public PlanPromptBuilder(ToolCatalog toolCatalog) {
        this.toolCatalog = Objects.requireNonNull(toolCatalog, "toolCatalog");
    }

    /**
     * 返回当前工具目录对应的系统提示词。
     */
    public String systemPrompt() {
        StringBuilder prompt = new StringBuilder(HEADER);
        for (ToolDefinition definition : toolCatalog.definitions()) {
            appendTool(prompt, definition);
        }
        return prompt.append('\n').append(RULES).toString();
    }

    private void appendTool(StringBuilder prompt, ToolDefinition definition) {
        ToolSchema schema = definition.schema();
        prompt.append("- ")
                .append(definition.name())
                .append(": ")
                .append(definition.description())
                .append('\n');
        prompt.append("  args: ")
                .append(renderArguments(schema))
                .append('\n');
        if (!schema.requiredArguments().isEmpty()) {
            prompt.append("  required: ")
                    .append(schema.requiredArguments().stream()
                            .sorted()
                            .collect(Collectors.joining(", ")))
                    .append('\n');
        }
    }

    /**
     * 参数按名称排序，保证同一份目录生成稳定、可测试的提示词。
     */
    private String renderArguments(ToolSchema schema) {
        return schema.argumentTypes().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> "\"" + entry.getKey() + "\": " + typeName(entry.getValue()))
                .collect(Collectors.joining(", ", "{", "}"));
    }

    private String typeName(Class<?> type) {
        if (type == String.class) {
            return "string";
        }
        if (Number.class.isAssignableFrom(type)) {
            return "number";
        }
        if (type == Boolean.class || type == boolean.class) {
            return "boolean";
        }
        if (java.util.List.class.isAssignableFrom(type)) {
            return "list";
        }
        if (Map.class.isAssignableFrom(type)) {
            return "object";
        }
        return type.getSimpleName();
    }
}
