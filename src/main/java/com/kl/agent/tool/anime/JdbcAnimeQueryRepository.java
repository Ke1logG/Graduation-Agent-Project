package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 使用 JdbcClient 查询 anime_db 的只读实现。
 */
public final class JdbcAnimeQueryRepository implements AnimeQueryRepository {

    private static final String SEARCH_SQL = """
            SELECT anime_id AS id,
                   title,
                   score,
                   `rank`,
                   popularity,
                   members,
                   start_year AS startYear,
                   type,
                   episodes
            FROM anime
            WHERE title LIKE ?
            ORDER BY score DESC, anime_id ASC
            LIMIT ?
            """;

    private static final String DETAIL_SQL = """
            SELECT anime_id AS id,
                   title,
                   score,
                   `rank`,
                   popularity,
                   members,
                   synopsis,
                   start_year AS startYear,
                   end_year AS endYear,
                   type,
                   episodes,
                   image_url AS imageUrl
            FROM anime
            WHERE anime_id = ?
            """;

    private static final String GENRES_SQL = """
            SELECT g.name
            FROM genre g
            JOIN anime_genre ag ON ag.genre_id = g.genre_id
            WHERE ag.anime_id = ?
            ORDER BY g.category, g.name
            """;

    private static final String STUDIOS_SQL = """
            SELECT s.name
            FROM studio s
            JOIN anime_studio ast ON ast.studio_id = s.studio_id
            WHERE ast.anime_id = ?
            ORDER BY s.name
            """;

    private final JdbcClient jdbcClient;

    public JdbcAnimeQueryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient");
    }

    @Override
    public List<Map<String, Object>> search(String query, int limit) {
        return jdbcClient.sql(SEARCH_SQL)
                .param("%" + query + "%")
                .param(limit)
                .query()
                .listOfRows();
    }

    @Override
    public Optional<Map<String, Object>> findById(int animeId) {
        return jdbcClient.sql(DETAIL_SQL)
                .param(animeId)
                .query()
                .listOfRows()
                .stream()
                .findFirst();
    }

    @Override
    public List<String> findGenres(int animeId) {
        return jdbcClient.sql(GENRES_SQL)
                .param(animeId)
                .query(String.class)
                .list();
    }

    @Override
    public List<String> findStudios(int animeId) {
        return jdbcClient.sql(STUDIOS_SQL)
                .param(animeId)
                .query(String.class)
                .list();
    }
}
