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

    private List<Map<String, Object>> filterResults = List.of();
    private List<Map<String, Object>> rankResults = List.of();
    private List<Map<String, Object>> compareResults = List.of();

    private String lastQuery;
    private int lastLimit;
    private int lastAnimeId;
    private AnimeFilter lastFilter;
    private List<Integer> lastRankIds;
    private String lastSortBy;
    private String lastOrder;
    private int lastRankLimit;
    private List<Integer> lastCompareIds;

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

    @Override
    public List<Map<String, Object>> filter(AnimeFilter filter) {
        lastFilter = filter;
        return filterResults;
    }

    @Override
    public List<Map<String, Object>> rank(List<Integer> animeIds,
                                          String sortBy,
                                          String order,
                                          int limit) {
        lastRankIds = List.copyOf(animeIds);
        lastSortBy = sortBy;
        lastOrder = order;
        lastRankLimit = limit;
        return rankResults;
    }

    @Override
    public List<Map<String, Object>> compare(List<Integer> animeIds) {
        lastCompareIds = List.copyOf(animeIds);
        return compareResults;
    }

    void filterReturns(List<Map<String, Object>> results) {
        filterResults = List.copyOf(results);
    }

    void rankReturns(List<Map<String, Object>> results) {
        rankResults = List.copyOf(results);
    }

    void compareReturns(List<Map<String, Object>> results) {
        compareResults = List.copyOf(results);
    }

    AnimeFilter lastFilter() {
        return lastFilter;
    }

    List<Integer> lastRankIds() {
        return lastRankIds;
    }

    String lastSortBy() {
        return lastSortBy;
    }

    String lastOrder() {
        return lastOrder;
    }

    int lastRankLimit() {
        return lastRankLimit;
    }

    List<Integer> lastCompareIds() {
        return lastCompareIds;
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
