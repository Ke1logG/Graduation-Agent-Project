package com.kl.agent.tool.anime;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;

/**
 * 比较多部动画的基础字段。
 */
public final class CompareAnimeTool implements Tool {

    private static final int MIN_IDS = 2;
    private static final int MAX_IDS = 10;

    private final AnimeQueryRepository repository;

    public CompareAnimeTool(AnimeQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public String name() {
        return "compare_anime";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        List<Integer> rawIds = AnimeToolArguments.requireIntList(
                args, "animeIds", MIN_IDS, MAX_IDS);
        List<Integer> animeIds = List.copyOf(new LinkedHashSet<>(rawIds));
        if (animeIds.size() < MIN_IDS) {
            throw new IllegalArgumentException("compare_anime 至少需要两个不同的 animeId");
        }

        List<Map<String, Object>> rows = repository.compare(animeIds);
        Map<Integer, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            byId.put(((Number) row.get("id")).intValue(), row);
        }

        List<Map<String, Object>> ordered = animeIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .toList();
        List<Integer> missingIds = animeIds.stream()
                .filter(id -> !byId.containsKey(id))
                .toList();

        return Map.of(
                "items", ordered,
                "count", ordered.size(),
                "missingIds", missingIds
        );
    }
}
