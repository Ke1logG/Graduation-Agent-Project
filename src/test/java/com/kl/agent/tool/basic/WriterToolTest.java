package com.kl.agent.tool.basic;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

class WriterToolTest {

    @TempDir
    Path workspace;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 测试1：在 runs/ 下写入字符串
     */
    @Test
    void writesStringUnderAllowedPath() throws Exception {
        WriterTool tool = new WriterTool(workspace, objectMapper);

        Object result = tool.execute(Map.of(
                "path", "runs/out.txt",
                "content", "hello"));

        assertThat(Files.readString(workspace.resolve("runs/out.txt")))
                .isEqualTo("hello");
        assertThat(((Map<?, ?>) result).get("written")).isEqualTo(true);
    }

    /**
     * 测试2：在 runs/ 下把 Map 序列化成 JSON
     */
    @Test
    void writesJsonValueUnderAllowedPath() throws Exception {
        WriterTool tool = new WriterTool(workspace, objectMapper);

        tool.execute(Map.of(
                "path", "runs/out.json",
                "content", Map.of("score", 9.29)));

        Map<?, ?> parsed = objectMapper.readValue(
                Files.readString(workspace.resolve("runs/out.json")),
                Map.class);
        assertThat(parsed.get("score")).isEqualTo(9.29);
    }

    /**
     * 测试3：绝对路径、路径穿越、白名单外目录、data/demo 和目录本身被拒绝
     */
    @Test
    void rejectsUnsafePaths() {
        WriterTool tool = new WriterTool(workspace, objectMapper);

        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", "runs/../secret.txt",
                "content", "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", "tmp/out.txt",
                "content", "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        // writer 只能写 runs/，不能污染 data/demo/ 输入目录
        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", "data/demo/out.json",
                "content", "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        // 恰好等于目录本身不是合法文件路径
        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", "runs",
                "content", "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", workspace.resolve("absolute.txt").toString(),
                "content", "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("绝对路径");
    }

    /**
     * 测试4：content 为空被拒绝
     */
    @Test
    void rejectsNullContent() {
        WriterTool tool = new WriterTool(workspace, objectMapper);

        assertThatThrownBy(() -> tool.execute(Map.of("path", "runs/out.txt")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("content");
    }

    /**
     * 测试5：重复写入会覆盖旧内容
     */
    @Test
    void replacesExistingContent() throws Exception {
        WriterTool tool = new WriterTool(workspace, objectMapper);

        tool.execute(Map.of("path", "runs/out.txt", "content", "first"));
        tool.execute(Map.of("path", "runs/out.txt", "content", "second"));

        assertThat(Files.readString(
                workspace.resolve("runs/out.txt"),
                StandardCharsets.UTF_8))
                .isEqualTo("second");
    }
}
