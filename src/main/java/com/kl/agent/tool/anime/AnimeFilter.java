package com.kl.agent.tool.anime;

import java.math.BigDecimal;

/**
 * filter_anime 的筛选条件；null 表示该条件不参与筛选。
 *
 * <p>数值范围统一由工具入口的 AnimeToolArguments 校验，这里只承载已校验的参数。</p>
 */
public record AnimeFilter(
        String genre,
        String type,
        Integer minYear,
        BigDecimal minScore,
        Integer maxEpisodes,
        int limit
) {

    public boolean hasCondition() {
        return genre != null
                || type != null
                || minYear != null
                || minScore != null
                || maxEpisodes != null;
    }
}
