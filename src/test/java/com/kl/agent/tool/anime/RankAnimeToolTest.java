package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class RankAnimeToolTest {

    /**
     * 测试1：排序参数和 id 子集传给仓库
     */
    @Test
    void passesIdsAndSortOptions() {
        FakeAnimeQueryRepository repository = fakeRepository();
        repository.rankReturns(List.of(
                Map.of("id", 2, "title", "B"),
                Map.of("id", 1, "title", "A")));
        RankAnimeTool tool = new RankAnimeTool(repository);

        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of(
                "animeIds", List.of(2, 1),
                "sortBy", "members",
                "order", "asc",
                "limit", 2));

        assertThat(repository.lastRankIds()).containsExactly(2, 1);
        assertThat(repository.lastSortBy()).isEqualTo("members");
        assertThat(repository.lastOrder()).isEqualTo("asc");
        assertThat(repository.lastRankLimit()).isEqualTo(2);
        assertThat(result.get("count")).isEqualTo(2);
    }

    /**
     * 测试2：默认按评分降序，limit 10，animeIds 为空表示全量
     */
    @Test
    void usesDefaults() {
        FakeAnimeQueryRepository repository = fakeRepository();
        RankAnimeTool tool = new RankAnimeTool(repository);

        tool.execute(Map.of());

        assertThat(repository.lastRankIds()).isEmpty();
        assertThat(repository.lastSortBy()).isEqualTo("score");
        assertThat(repository.lastOrder()).isEqualTo("desc");
        assertThat(repository.lastRankLimit()).isEqualTo(10);
    }

    /**
     * 测试3：非法排序字段、排序方向和 id 列表类型被拒绝
     */
    @Test
    void rejectsInvalidArguments() {
        RankAnimeTool tool = new RankAnimeTool(fakeRepository());

        assertThatThrownBy(() -> tool.execute(Map.of("sortBy", "title")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("排序字段");

        assertThatThrownBy(() -> tool.execute(Map.of("order", "sideways")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("order");

        assertThatThrownBy(() -> tool.execute(Map.of("animeIds", "not-a-list")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("animeIds");
    }

    /**
     * 测试4：显式传入空列表表示上游没有候选，直接返回空结果而不是报错
     */
    @Test
    void returnsEmptyResultForExplicitEmptyIds() {
        RankAnimeTool tool = new RankAnimeTool(fakeRepository());

        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of("animeIds", List.of()));

        assertThat((List<?>) result.get("items")).isEmpty();
        assertThat(result.get("count")).isEqualTo(0);
    }

    private FakeAnimeQueryRepository fakeRepository() {
        return new FakeAnimeQueryRepository(List.of(), Map.of(), List.of(), List.of());
    }
}
