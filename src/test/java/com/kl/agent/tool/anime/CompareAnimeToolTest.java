package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class CompareAnimeToolTest {

    /**
     * 测试1：按请求顺序返回存在的动画，并报告缺失 id
     */
    @Test
    void preservesRequestOrderAndReportsMissingIds() {
        FakeAnimeQueryRepository repository = fakeRepository();
        repository.compareReturns(List.of(
                Map.of("id", 1, "title", "A"),
                Map.of("id", 3, "title", "C")));
        CompareAnimeTool tool = new CompareAnimeTool(repository);

        Map<?, ?> result = (Map<?, ?>) tool.execute(
                Map.of("animeIds", List.of(3, 1, 2)));

        assertThat(repository.lastCompareIds()).containsExactly(3, 1, 2);
        assertThat(result.get("count")).isEqualTo(2);

        List<?> items = (List<?>) result.get("items");
        assertThat(items).hasSize(2);
        assertThat(((Map<?, ?>) items.get(0)).get("id")).isEqualTo(3);
        assertThat(((Map<?, ?>) items.get(1)).get("id")).isEqualTo(1);

        List<?> missing = (List<?>) result.get("missingIds");
        assertThat(missing).hasSize(1);
        assertThat(missing.get(0)).isEqualTo(2);
    }

    /**
     * 测试2：重复 id 会去重，去重后不足两个则拒绝
     */
    @Test
    void rejectsDuplicateOrTooFewIds() {
        CompareAnimeTool tool = new CompareAnimeTool(fakeRepository());

        assertThatThrownBy(() -> tool.execute(Map.of("animeIds", List.of(1, 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("两个不同");

        assertThatThrownBy(() -> tool.execute(Map.of("animeIds", List.of(1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("数量");
    }

    /**
     * 测试3：非法列表类型和过多 id 被拒绝
     */
    @Test
    void rejectsInvalidList() {
        CompareAnimeTool tool = new CompareAnimeTool(fakeRepository());

        assertThatThrownBy(() -> tool.execute(Map.of("animeIds", "1,2")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("数组");

        assertThatThrownBy(() -> tool.execute(Map.of(
                "animeIds", List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("数量");
    }

    private FakeAnimeQueryRepository fakeRepository() {
        return new FakeAnimeQueryRepository(List.of(), Map.of(), List.of(), List.of());
    }
}
