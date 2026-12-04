package com.kl.agent.tool.anime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;

/**
 * 按标题搜索动画。
 */
public final class SearchAnimeTool implements Tool {

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 50;

    private final AnimeQueryRepository repository;

    public SearchAnimeTool(AnimeQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public String name() {
        return "search_anime";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        String query = AnimeToolArguments.requireString(args, "query");
        int limit = AnimeToolArguments.optionalBoundedInt(
                args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT);

        List<Map<String, Object>> items = repository.search(query, limit);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("count", items.size());
        return result;
    }
}
