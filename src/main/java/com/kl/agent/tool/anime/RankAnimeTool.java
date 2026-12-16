package com.kl.agent.tool.anime;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.kl.agent.tool.Tool;

/**
 * 按评分、人数、年份、集数、排名或人气排序。
 */
public final class RankAnimeTool implements Tool {

    private static final Set<String> SORT_FIELDS = Set.of(
            "score", "members", "startYear", "episodes", "rank", "popularity");
    private static final Set<String> ORDERS = Set.of("asc", "desc");

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 100;
    private static final int MAX_IDS = 100;

    private final AnimeQueryRepository repository;

    public RankAnimeTool(AnimeQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public String name() {
        return "rank_anime";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        // 未传 animeIds 表示全表排行；显式传空列表表示上游没有候选，直接返回空结果
        Object rawIds = args.get("animeIds");
        List<Integer> animeIds;
        if (rawIds == null) {
            animeIds = List.of();
        } else {
            List<Integer> requested = AnimeToolArguments.requireIntList(
                    args, "animeIds", 0, MAX_IDS);
            animeIds = List.copyOf(new LinkedHashSet<>(requested));
            if (animeIds.isEmpty()) {
                return Map.of("items", List.of(), "count", 0);
            }
        }

        String sortBy = AnimeToolArguments.optionalString(args, "sortBy", "score");
        String order = AnimeToolArguments.optionalString(args, "order", "desc")
                .toLowerCase(Locale.ROOT);
        int limit = AnimeToolArguments.optionalBoundedInt(
                args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT);

        if (!SORT_FIELDS.contains(sortBy)) {
            throw new IllegalArgumentException("不支持的排序字段: " + sortBy);
        }
        if (!ORDERS.contains(order)) {
            throw new IllegalArgumentException("order 只能是 asc 或 desc");
        }

        List<Map<String, Object>> items =
                repository.rank(animeIds, sortBy, order, limit);

        return Map.of(
                "items", items,
                "count", items.size()
        );
    }
}
