package com.kl.agent.tool.anime;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * filter_anime 的筛选条件；null 表示该条件不参与筛选。
 */
public record AnimeFilter(
        String genre,
        String type,
        Integer minYear,
        BigDecimal minScore,
        Integer maxEpisodes,
        int limit
) {

    public AnimeFilter {
        if (limit < 1) {
            throw new IllegalArgumentException("limit 必须大于 0");
        }
        if (minYear != null && minYear < 1900) {
            throw new IllegalArgumentException("minYear 不能小于 1900");
        }
        if (minScore != null
                && (minScore.signum() < 0
                || minScore.compareTo(BigDecimal.TEN) > 0)) {
            throw new IllegalArgumentException("minScore 必须在 0..10 之间");
        }
        if (maxEpisodes != null && maxEpisodes < 1) {
            throw new IllegalArgumentException("maxEpisodes 必须大于 0");
        }
    }

    public boolean hasCondition() {
        return genre != null
                || type != null
                || minYear != null
                || minScore != null
                || maxEpisodes != null;
    }
}
