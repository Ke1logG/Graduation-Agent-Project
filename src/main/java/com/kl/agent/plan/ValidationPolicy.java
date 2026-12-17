package com.kl.agent.plan;

import java.util.Objects;
import java.util.Set;

import com.kl.agent.tool.anime.AnimeSortField;
import com.kl.agent.tool.basic.AllowedPaths;

/**
 * L3 执行前策略：限制计划规模、读写路径和排序字段。
 *
 * @param maxSteps                 单个计划允许的最大步骤数
 * @param allowedReadPathPrefixes  读取工具允许的文件路径前缀（统一使用 /）
 * @param allowedWritePathPrefixes 写入工具允许的文件路径前缀（统一使用 /）
 * @param allowedSortFields        rank_anime 允许的排序字段
 */
public record ValidationPolicy(
        int maxSteps,
        Set<String> allowedReadPathPrefixes,
        Set<String> allowedWritePathPrefixes,
        Set<String> allowedSortFields
) {

    public ValidationPolicy {
        if (maxSteps <= 0) {
            throw new IllegalArgumentException("maxSteps 必须大于 0");
        }
        Objects.requireNonNull(allowedReadPathPrefixes, "allowedReadPathPrefixes");
        Objects.requireNonNull(allowedWritePathPrefixes, "allowedWritePathPrefixes");
        Objects.requireNonNull(allowedSortFields, "allowedSortFields");
        allowedReadPathPrefixes = Set.copyOf(allowedReadPathPrefixes);
        allowedWritePathPrefixes = Set.copyOf(allowedWritePathPrefixes);
        allowedSortFields = Set.copyOf(allowedSortFields);
    }

    public static ValidationPolicy defaults() {
        return new ValidationPolicy(
                20,
                AllowedPaths.readPathPrefixes(),
                AllowedPaths.writePathPrefixes(),
                AnimeSortField.allowedNames()
        );
    }
}
