package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 动漫元数据查询接口。
 *
 * <p>把 SQL 访问从 Tool 中隔离出来，单元测试可以用 Fake 实现，不必连 MySQL。</p>
 */
public interface AnimeQueryRepository {

    List<Map<String, Object>> search(String query, int limit);

    Optional<Map<String, Object>> findById(int animeId);

    List<String> findGenres(int animeId);

    List<String> findStudios(int animeId);

    List<Map<String, Object>> filter(AnimeFilter filter);

    List<Map<String, Object>> rank(List<Integer> animeIds,
                                   String sortBy,
                                   String order,
                                   int limit);

    List<Map<String, Object>> compare(List<Integer> animeIds);
}
