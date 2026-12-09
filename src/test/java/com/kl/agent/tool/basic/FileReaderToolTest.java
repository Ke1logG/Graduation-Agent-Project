package com.kl.agent.tool.basic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

class FileReaderToolTest {

    @TempDir
    Path workspace;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 测试1：读取纯文本文件
     */
    @Test
    void readsTextFile() throws Exception {
        Path file = workspace.resolve("data/demo/task_input.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "hello");

        FileReaderTool tool = new FileReaderTool(workspace, objectMapper);

        assertThat(tool.execute(Map.of("path", "data/demo/task_input.txt")))
                .isEqualTo("hello");
    }

    /**
     * 测试2：读取 JSON 文件并解析成对象
     */
    @Test
    void parsesJsonFile() throws Exception {
        Path file = workspace.resolve("data/demo/anime_ids.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "[1, 2, 3]");

        FileReaderTool tool = new FileReaderTool(workspace, objectMapper);

        Object result = tool.execute(Map.of("path", "data/demo/anime_ids.json"));

        assertThat(result).isInstanceOf(List.class);
        List<?> ids = (List<?>) result;
        assertThat(ids).hasSize(3);
        assertThat(ids.get(0)).isEqualTo(1);
        assertThat(ids.get(1)).isEqualTo(2);
        assertThat(ids.get(2)).isEqualTo(3);
    }

    /**
     * 测试3：路径穿越、绝对路径和缺失文件被拒绝
     */
    @Test
    void rejectsUnsafeOrMissingFiles() {
        FileReaderTool tool = new FileReaderTool(workspace, objectMapper);

        assertThatThrownBy(() -> tool.execute(Map.of("path", "../secret.txt")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        assertThatThrownBy(() -> tool.execute(Map.of(
                "path", workspace.resolve("absolute.txt").toString())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("绝对路径");

        assertThatThrownBy(() -> tool.execute(Map.of("path", "data/demo/missing.txt")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("读取文件失败");
    }

    /**
     * 测试4：前缀伪装和归一化穿越
     * data/demo-evil 不是 data/demo 的子目录；data/demo/../../ 归一化后会逃出白名单。
     */
    @Test
    void rejectsPrefixDisguiseAndNormalizedTraversal() {
        FileReaderTool tool = new FileReaderTool(workspace, objectMapper);

        // 字符串前缀看起来像 data/demo，但路径段并不相同
        assertThatThrownBy(() -> tool.execute(Map.of("path", "data/demo-evil/x.txt")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");

        // 归一化后落在 workspace 之外
        assertThatThrownBy(() -> tool.execute(
                Map.of("path", "data/demo/../../secret.txt")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("白名单");
    }

    /**
     * 测试5：仓库内的 demo 文件可被读取
     */
    @Test
    void readsRepositoryDemoFiles() {
        FileReaderTool tool = new FileReaderTool(Path.of("."), objectMapper);

        assertThat(tool.execute(Map.of("path", "data/demo/anime_ids.json")))
                .isInstanceOf(List.class);
        assertThat(tool.execute(Map.of("path", "data/demo/task_input.txt")))
                .isInstanceOf(String.class)
                .asString()
                .contains("Find high-rated anime");
    }
}
