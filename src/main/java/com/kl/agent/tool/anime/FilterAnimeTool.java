package com.kl.agent.tool.anime;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;

/**
 * 按题材、类型、年份、评分和集数筛选动画。
 */
public final class FilterAnimeTool implements Tool {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    private final AnimeQueryRepository repository;

    public FilterAnimeTool(AnimeQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public String name() {
        return "filter_anime";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        String genre = AnimeToolArguments.optionalString(args, "genre");
        String type = AnimeToolArguments.optionalString(args, "type");
        Integer minYear = AnimeToolArguments.optionalBoundedIntOrNull(
                args, "minYear", 1900, 2100);
        BigDecimal minScore = AnimeToolArguments.optionalBigDecimal(
                args, "minScore", BigDecimal.ZERO, BigDecimal.TEN);
        Integer maxEpisodes = AnimeToolArguments.optionalBoundedIntOrNull(
                args, "maxEpisodes", 1, 10_000);
        int limit = AnimeToolArguments.optionalBoundedInt(
                args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT);

        AnimeFilter filter = new AnimeFilter(
                genre, type, minYear, minScore, maxEpisodes, limit);
        if (!filter.hasCondition()) {
            throw new IllegalArgumentException("filter_anime 至少需要一个筛选条件");
        }

        List<Map<String, Object>> items = repository.filter(filter);
        List<Integer> ids = items.stream()
                .map(row -> ((Number) row.get("id")).intValue())
                .toList();

        return Map.of(
                "items", items,
                "ids", ids,
                "count", items.size()
        );
    }
}
