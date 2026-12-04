package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

class SearchAnimeToolTest {

    /**
     * 测试1：返回 items 和 count，并使用默认 limit
     */
    @Test
    void returnsItemsAndCount() {
        FakeAnimeQueryRepository repository = new FakeAnimeQueryRepository(
                List.of(
                        Map.of("id", 1, "title", "Sousou no Frieren", "score", 9.29),
                        Map.of("id", 2, "title", "Frieren Special", "score", 8.0)),
                Map.of(),
                List.of(),
                List.of());
        SearchAnimeTool tool = new SearchAnimeTool(repository);

        Map<?, ?> result = (Map<?, ?>) tool.execute(Map.of("query", "Frieren"));

        assertThat(result.get("count")).isEqualTo(2);
        assertThat((List<?>) result.get("items")).hasSize(2);
        assertThat(repository.lastQuery()).isEqualTo("Frieren");
        assertThat(repository.lastLimit()).isEqualTo(10);
    }

    /**
     * 测试2：显式 limit 会传给仓库
     */
    @Test
    void passesLimitToRepository() {
        FakeAnimeQueryRepository repository = new FakeAnimeQueryRepository(
                List.of(), Map.of(), List.of(), List.of());
        SearchAnimeTool tool = new SearchAnimeTool(repository);

        tool.execute(Map.of("query", "Frieren", "limit", 3));

        assertThat(repository.lastLimit()).isEqualTo(3);
    }

    /**
     * 测试3：空 query 和越界 limit 被拒绝
     */
    @Test
    void rejectsInvalidArguments() {
        SearchAnimeTool tool = new SearchAnimeTool(
                new FakeAnimeQueryRepository(List.of(), Map.of(), List.of(), List.of()));

        assertThatThrownBy(() -> tool.execute(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("query");

        assertThatThrownBy(() -> tool.execute(Map.of("query", "  ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("query");

        assertThatThrownBy(() -> tool.execute(Map.of("query", "Frieren", "limit", 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");

        assertThatThrownBy(() -> tool.execute(Map.of("query", "Frieren", "limit", 51)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit");
    }
}
