package com.kl.agent.tool.anime;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;

/**
 * 按动画 id 获取详情，并合并题材和制作公司。
 */
public final class GetAnimeDetailTool implements Tool {

    private final AnimeQueryRepository repository;

    public GetAnimeDetailTool(AnimeQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public String name() {
        return "get_anime_detail";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        int animeId = AnimeToolArguments.requirePositiveInt(args, "animeId");

        Map<String, Object> detail = repository.findById(animeId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "动画不存在: " + animeId));

        Map<String, Object> result = new LinkedHashMap<>(detail);
        result.put("genres", repository.findGenres(animeId));
        result.put("studios", repository.findStudios(animeId));
        return result;
    }
}
