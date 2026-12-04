package com.kl.agent.tool.anime;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class FilterAnimeToolTest {

    /**
     * 测试1：所有筛选条件传给仓库，并返回 ids/count
     */
    @Test
    void passesConditionsAndReturnsIds() {
        FakeAnimeQueryRepository repository = fakeRepository();
        repository.filterReturns(List.of(
                Map.of("id", 10, "title", "A", "score", 9.0),
                Map.of("id", 11, "title", "B", "score", 8.8)));
        FilterAnimeTool tool = new FilterAnimeTool(repository);

        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of(
                "genre", "Sci-Fi",
                "type", "TV",
                "minYear", 2019,
                "minScore", 8.5,
                "maxEpisodes", 24,
                "limit", 5));

        AnimeFilter filter = repository.lastFilter();
        assertThat(filter.genre()).isEqualTo("Sci-Fi");
        assertThat(filter.type()).isEqualTo("TV");
        assertThat(filter.minYear()).isEqualTo(2019);
        assertThat(filter.minScore()).isEqualByComparingTo("8.5");
        assertThat(filter.maxEpisodes()).isEqualTo(24);
        assertThat(filter.limit()).isEqualTo(5);

        assertThat(result.get("count")).isEqualTo(2);
        List<?> ids = (List<?>) result.get("ids");
        assertThat(ids).hasSize(2);
        assertThat(ids.get(0)).isEqualTo(10);
        assertThat(ids.get(1)).isEqualTo(11);
    }

    /**
     * 测试2：没有任何筛选条件时拒绝，避免无条件扫描
     */
    @Test
    void rejectsEmptyFilters() {
        FilterAnimeTool tool = new FilterAnimeTool(fakeRepository());

        assertThatThrownBy(() -> tool.execute(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("至少需要一个筛选条件");
    }

    /**
     * 测试3：越界参数被拒绝
     */
    @Test
    void rejectsOutOfRangeValues() {
        FilterAnimeTool tool = new FilterAnimeTool(fakeRepository());

        assertThatThrownBy(() -> tool.execute(Map.of("minScore", 11)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("minScore");

        assertThatThrownBy(() -> tool.execute(Map.of("limit", 201)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");

        assertThatThrownBy(() -> tool.execute(Map.of("maxEpisodes", 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxEpisodes");
    }

    private FakeAnimeQueryRepository fakeRepository() {
        return new FakeAnimeQueryRepository(List.of(), Map.of(), List.of(), List.of());
    }
}
