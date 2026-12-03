package com.kl.agent.tool.basic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 文件读取工具：只允许读取 data/demo/ 或 runs/。
 *
 * <p>纯文本返回字符串；.json 文件解析成 Map/List 等对象。</p>
 */
public final class FileReaderTool implements Tool {

    private static final String[] ALLOWED_PREFIXES = {"data/demo", "runs"};

    private final PathGuard pathGuard;
    private final ObjectMapper objectMapper;

    public FileReaderTool(Path workspace, ObjectMapper objectMapper) {
        this.pathGuard = new PathGuard(workspace, ALLOWED_PREFIXES);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public String name() {
        return "file_reader";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        String rawPath = requireString(args, "path");
        Path target = pathGuard.resolve(rawPath);

        try {
            String text = Files.readString(target, StandardCharsets.UTF_8);
            if (rawPath.toLowerCase(Locale.ROOT).endsWith(".json")) {
                return objectMapper.readValue(text, Object.class);
            }
            return text;
        } catch (IOException e) {
            throw new IllegalArgumentException("读取文件失败: " + rawPath, e);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("JSON 文件格式错误: " + rawPath, e);
        }
    }

    private static String requireString(Map<String, Object> args, String name) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " 必须是非空字符串");
        }
        return text;
    }
}
