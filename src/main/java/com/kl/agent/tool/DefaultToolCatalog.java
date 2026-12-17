package com.kl.agent.tool;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.kl.agent.tool.basic.AllowedPaths;

/**
 * 当前项目的静态工具目录。
 *
 * <p>P1 先提供 8 个工具的定义；真实工具实现会按这些定义注册。
 * 规划提示词和 PlanValidator 都从这里取同一份契约。</p>
 */
public final class DefaultToolCatalog implements ToolCatalog {

    private static final List<ToolDefinition> DEFINITIONS = List.of(
            definition("search_anime",
                    "按标题搜索动画，返回 {items: [{id, title, score, ...}], count: number}。",
                    Map.of("query", String.class, "limit", Number.class),
                    "query"),
            definition("get_anime_detail",
                    "按动画 id 获取详情，返回 {id, title, score, ..., genres: [string], studios: [string]}。",
                    Map.of("animeId", Number.class),
                    "animeId"),
            definition("filter_anime",
                    "按题材、类型、年份、评分、集数筛选动画，"
                            + "返回 {items: [...], ids: [number], count: number}。",
                    Map.of("genre", String.class, "type", String.class,
                            "minYear", Number.class, "minScore", Number.class,
                            "maxEpisodes", Number.class, "limit", Number.class)),
            definition("rank_anime",
                    "按指定指标排序；sortBy 只能是 score、members、startYear、episodes、rank、popularity；"
                            + "返回 {items: [...], count: number}。",
                    Map.of("animeIds", List.class, "sortBy", String.class,
                            "order", String.class, "limit", Number.class)),
            definition("compare_anime",
                    "比较多部动画的评分、集数、年份等字段，"
                            + "返回 {items: [...], count: number, missingIds: [number]}。",
                    Map.of("animeIds", List.class),
                    "animeIds"),
            definition("calculator",
                    "计算四则运算表达式，支持 + - * / 和括号；"
                            + "返回 {expression: string, value: number}。",
                    Map.of("expression", String.class),
                    "expression"),
            definition("writer",
                    "把内容写入文件；path 必须以 " + AllowedPaths.RUNS_DIR
                            + "/ 开头并指向具体文件（如 " + AllowedPaths.RUNS_DIR
                            + "/result.json）；"
                            + "content 可以是普通文本或 $sN 引用字符串，不要直接写 JSON 对象；"
                            + "返回 {written: boolean, path: string, bytes: number}。",
                    Map.of("path", String.class, "content", String.class),
                    "path", "content"),
            definition("file_reader",
                    "读取 " + AllowedPaths.DEMO_DIR + "/ 或 " + AllowedPaths.RUNS_DIR
                            + "/ 下的文件，返回 {path, content, size}；"
                            + "JSON 文件会解析后放入 content，下游可用 $sN.content 引用。",
                    Map.of("path", String.class),
                    "path")
    );

    //重写接口方法，返回工具表回去
    @Override
    public List<ToolDefinition> definitions() {
        return DEFINITIONS;
    }

    //封装工厂方法，构造工具的时候不用重复new
    private static ToolDefinition definition(String name,
                                            String description,
                                            Map<String, Class<?>> argumentTypes,
                                            String... requiredArguments) {
        return new ToolDefinition(
                name,
                description,
                new ToolSchema(name, argumentTypes, Set.of(requiredArguments))
        );
    }
}
