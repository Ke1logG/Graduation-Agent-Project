package com.kl.agent.tool.anime;

import java.util.ArrayList;
import java.util.Collections;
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

    private static final String BASE_SELECT = """
            SELECT a.anime_id AS id,
                   a.title,
                   a.score,
                   a.`rank`,
                   a.popularity,
                   a.members,
                   a.start_year AS startYear,
                   a.end_year AS endYear,
                   a.type,
                   a.episodes
            FROM anime a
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

    @Override
    public List<Map<String, Object>> filter(AnimeFilter filter) {
        StringBuilder sql = new StringBuilder(BASE_SELECT);
        List<Object> params = new ArrayList<>();

        if (filter.genre() != null) {
            sql.append("""
                    JOIN anime_genre ag ON ag.anime_id = a.anime_id
                    JOIN genre g ON g.genre_id = ag.genre_id
                    """);
        }

        sql.append(" WHERE 1 = 1");
        if (filter.genre() != null) {
            sql.append(" AND g.name = ?");
            params.add(filter.genre());
        }
        if (filter.type() != null) {
            sql.append(" AND a.type = ?");
            params.add(filter.type());
        }
        if (filter.minYear() != null) {
            sql.append(" AND a.start_year >= ?");
            params.add(filter.minYear());
        }
        if (filter.minScore() != null) {
            sql.append(" AND a.score >= ?");
            params.add(filter.minScore());
        }
        if (filter.maxEpisodes() != null) {
            sql.append(" AND a.episodes <= ?");
            params.add(filter.maxEpisodes());
        }

        sql.append(" ORDER BY a.score DESC, a.anime_id ASC LIMIT ?");
        params.add(filter.limit());

        return jdbcClient.sql(sql.toString())
                .params(params)
                .query()
                .listOfRows();
    }

    @Override
    public List<Map<String, Object>> rank(List<Integer> animeIds,
                                          String sortBy,
                                          String order,
                                          int limit) {
        String column = switch (sortBy) {
            case "score" -> "a.score";
            case "members" -> "a.members";
            case "startYear" -> "a.start_year";
            case "episodes" -> "a.episodes";
            case "rank" -> "a.`rank`";
            case "popularity" -> "a.popularity";
            default -> throw new IllegalArgumentException("不支持的排序字段: " + sortBy);
        };
        String direction = "asc".equalsIgnoreCase(order) ? "ASC" : "DESC";

        StringBuilder sql = new StringBuilder(BASE_SELECT);
        List<Object> params = new ArrayList<>();

        if (!animeIds.isEmpty()) {
            sql.append(" WHERE a.anime_id IN (")
                    .append(placeholders(animeIds.size()))
                    .append(')');
            params.addAll(animeIds);
        }

        sql.append(" ORDER BY ")
                .append(column)
                .append(' ')
                .append(direction)
                .append(", a.anime_id ASC LIMIT ?");
        params.add(limit);

        return jdbcClient.sql(sql.toString())
                .params(params)
                .query()
                .listOfRows();
    }

    @Override
    public List<Map<String, Object>> compare(List<Integer> animeIds) {
        if (animeIds.isEmpty()) {
            return List.of();
        }

        String sql = BASE_SELECT
                + " WHERE a.anime_id IN ("
                + placeholders(animeIds.size())
                + ")";
        return jdbcClient.sql(sql)
                .params(animeIds)
                .query()
                .listOfRows();
    }

    private static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }
}
