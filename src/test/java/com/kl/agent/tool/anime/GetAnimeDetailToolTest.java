package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class GetAnimeDetailToolTest {

    /**
     * 测试1：详情合并题材和制作公司
     */
    @Test
    void mergesDetailGenresAndStudios() {
        FakeAnimeQueryRepository repository = new FakeAnimeQueryRepository(
                List.of(),
                Map.of("id", 1, "title", "Sousou no Frieren", "score", 9.29),
                List.of("Adventure", "Fantasy"),
                List.of("Madhouse"));
        GetAnimeDetailTool tool = new GetAnimeDetailTool(repository);

        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of("animeId", 1));

        assertThat(result.get("id")).isEqualTo(1);
        assertThat(result.get("title")).isEqualTo("Sousou no Frieren");

        List<?> genres = (List<?>) result.get("genres");
        assertThat(genres).hasSize(2);
        assertThat(genres.get(0)).isEqualTo("Adventure");
        assertThat(genres.get(1)).isEqualTo("Fantasy");

        List<?> studios = (List<?>) result.get("studios");
        assertThat(studios).hasSize(1);
        assertThat(studios.get(0)).isEqualTo("Madhouse");
        assertThat(repository.lastAnimeId()).isEqualTo(1);
    }

    /**
     * 测试2：id 不存在时返回明确错误
     */
    @Test
    void rejectsMissingAnime() {
        GetAnimeDetailTool tool = new GetAnimeDetailTool(
                new FakeAnimeQueryRepository(List.of(), null, List.of(), List.of()));

        assertThatThrownBy(() -> tool.execute(Map.of("animeId", 999)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("动画不存在");
    }

    /**
     * 测试3：非法 animeId 被拒绝
     */
    @Test
    void rejectsInvalidAnimeId() {
        GetAnimeDetailTool tool = new GetAnimeDetailTool(
                new FakeAnimeQueryRepository(List.of(), Map.of(), List.of(), List.of()));

        assertThatThrownBy(() -> tool.execute(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("animeId");

        assertThatThrownBy(() -> tool.execute(Map.of("animeId", 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("animeId");

        assertThatThrownBy(() -> tool.execute(Map.of("animeId", "1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("animeId");
    }
}
