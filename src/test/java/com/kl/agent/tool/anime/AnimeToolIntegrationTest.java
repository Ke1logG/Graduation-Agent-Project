package com.kl.agent.tool.anime;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 真实 MySQL 集成测试；普通 mvn test 不执行。
 *
 * <pre>
 * mvn -Dtest=AnimeToolIntegrationTest -Ddb.integration=true test
 * </pre>
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class AnimeToolIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    /**
     * 测试1：真实搜索结果可以被详情工具消费
     */
    @Test
    void searchesAndReadsDetailFromRealDatabase() {
        AnimeQueryRepository repository = new JdbcAnimeQueryRepository(jdbcClient);
        SearchAnimeTool searchTool = new SearchAnimeTool(repository);
        GetAnimeDetailTool detailTool = new GetAnimeDetailTool(repository);

        Map<?, ?> search = (Map<?, ?>) searchTool.execute(
                Map.of("query", "Frieren", "limit", 5));
        List<?> items = (List<?>) search.get("items");

        assertThat(items).isNotEmpty();
        Map<?, ?> first = (Map<?, ?>) items.get(0);
        int animeId = ((Number) first.get("id")).intValue();

        Map<?, ?> detail = (Map<?, ?>) detailTool.execute(
                Map.of("animeId", animeId));

        assertThat(detail.get("id")).isEqualTo(animeId);
        assertThat((String) detail.get("title")).containsIgnoringCase("Frieren");
        assertThat(detail.get("genres")).isInstanceOf(List.class);
        assertThat(detail.get("studios")).isInstanceOf(List.class);
    }

    /**
     * 测试2：limit 生效
     */
    @Test
    void respectsSearchLimit() {
        SearchAnimeTool tool = new SearchAnimeTool(
                new JdbcAnimeQueryRepository(jdbcClient));

        Map<?, ?> result = (Map<?, ?>) tool.execute(
                Map.of("query", "a", "limit", 1));

        assertThat((List<?>) result.get("items")).hasSize(1);
    }
}
