package com.kl.agent.tool;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 内存工具注册表：按工具名查找 {@link Tool}。
 */
public final class ToolRegistry {

    private final Map<String, Tool> tools;

    //工具登记：先校验合法后，把副本存到不可变的表中
    public ToolRegistry(Tool... tools) {
        Map<String, Tool> byName = new LinkedHashMap<>();
        for (Tool tool : tools) {
            Objects.requireNonNull(tool, "tool");
            String name = tool.name();
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("工具名不能为空");
            }
            if (byName.putIfAbsent(name, tool) != null) {
                throw new IllegalArgumentException("工具名重复: " + name);
            }
        }
        this.tools = Map.copyOf(byName);
    }

    //查找工具的方法，便于找到对应工具（Optional表示不一定存在，要调用方处理）
    public Optional<Tool> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(tools.get(name));
    }

    /**
     * 返回已注册工具名；供目录一致性校验和后续运行记录使用。
     */
    public Set<String> names() {
        return tools.keySet();
    }
}
