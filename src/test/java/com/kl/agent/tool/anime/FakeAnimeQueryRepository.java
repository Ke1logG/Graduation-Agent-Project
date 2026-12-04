package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 测试用动漫查询仓库：返回固定数据并记录调用参数。
 */
final class FakeAnimeQueryRepository implements AnimeQueryRepository {

    private final List<Map<String, Object>> searchResults;
    private final Map<String, Object> detail;
    private final List<String> genres;
    private final List<String> studios;

    private String lastQuery;
    private int lastLimit;
    private int lastAnimeId;

    FakeAnimeQueryRepository(List<Map<String, Object>> searchResults,
                             Map<String, Object> detail,
                             List<String> genres,
                             List<String> studios) {
        this.searchResults = List.copyOf(searchResults);
        this.detail = detail;
        this.genres = List.copyOf(genres);
        this.studios = List.copyOf(studios);
    }

    @Override
    public List<Map<String, Object>> search(String query, int limit) {
        lastQuery = query;
        lastLimit = limit;
        return searchResults;
    }

    @Override
    public Optional<Map<String, Object>> findById(int animeId) {
        lastAnimeId = animeId;
        return Optional.ofNullable(detail);
    }

    @Override
    public List<String> findGenres(int animeId) {
        return genres;
    }

    @Override
    public List<String> findStudios(int animeId) {
        return studios;
    }

    String lastQuery() {
        return lastQuery;
    }

    int lastLimit() {
        return lastLimit;
    }

    int lastAnimeId() {
        return lastAnimeId;
    }
}
