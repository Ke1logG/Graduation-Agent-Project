package com.kl.agent.tool.anime;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * rank_anime 允许的排序字段：对外名称和 SQL 列名的唯一来源。
 *
 * <p>校验器白名单、工具参数检查和 JDBC 排序拼接都从这里取，避免多处硬编码漂移。</p>
 */
public enum AnimeSortField {

    SCORE("score", "a.score"),
    MEMBERS("members", "a.members"),
    START_YEAR("startYear", "a.start_year"),
    EPISODES("episodes", "a.episodes"),
    RANK("rank", "a.`rank`"),
    POPULARITY("popularity", "a.popularity");

    private final String fieldName;
    private final String sqlColumn;

    AnimeSortField(String fieldName, String sqlColumn) {
        this.fieldName = fieldName;
        this.sqlColumn = sqlColumn;
    }

    public String fieldName() {
        return fieldName;
    }

    public String sqlColumn() {
        return sqlColumn;
    }

    /**
     * 给一个对外字段名字符串，查它是不是白名单里的合法字段；是就返回对应的枚举，不是就返回空
     */
    public static Optional<AnimeSortField> from(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Arrays.stream(values())
                .filter(field -> field.fieldName.equals(name))
                .findFirst();
    }

    /**
     * 把所有合法的对外字段名收集成一个只读集合，供校验器白名单使用。
     */
    public static Set<String> allowedNames() {
        return Arrays.stream(values())
                .map(AnimeSortField::fieldName)
                .collect(Collectors.toUnmodifiableSet());
    }
}
