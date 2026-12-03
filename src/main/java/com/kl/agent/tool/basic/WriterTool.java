package com.kl.agent.tool.basic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Objects;

import com.kl.agent.tool.Tool;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 文件写入工具：只允许写入 runs/ 或 data/demo/。
 *
 * <p>使用临时文件 + 原子替换，降低进程中断留下半截文件的风险。</p>
 */
public final class WriterTool implements Tool {

    private static final String[] ALLOWED_PREFIXES = {"runs", "data/demo"};

    private final PathGuard pathGuard;
    private final ObjectMapper objectMapper;

    public WriterTool(Path workspace, ObjectMapper objectMapper) {
        this.pathGuard = new PathGuard(workspace, ALLOWED_PREFIXES);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public String name() {
        return "writer";
    }

    @Override
    public Object execute(Map<String, Object> args) {
        String rawPath = requireString(args, "path");
        Object content = args.get("content");
        if (content == null) {
            throw new IllegalArgumentException("content 不能为空");
        }

        Path target = pathGuard.resolve(rawPath);
        byte[] bytes = toBytes(content);

        try {
            Path parent = target.getParent();
            Files.createDirectories(parent);
            Path temp = Files.createTempFile(parent, ".writer-", ".tmp");
            try {
                Files.write(temp, bytes);
                moveIntoPlace(temp, target);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new IllegalStateException("写入文件失败: " + target, e);
        }

        return Map.of(
                "written", true,
                "path", target.toString(),
                "bytes", bytes.length
        );
    }

    /**
     * String 按原文写入；Map/List/数字等按 JSON 写入。
     */
    private byte[] toBytes(Object content) {
        if (content instanceof String text) {
            return text.getBytes(StandardCharsets.UTF_8);
        }
        try {
            return objectMapper.writeValueAsBytes(content);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("content 无法序列化为 JSON", e);
        }
    }

    /**
     * 优先原子替换；文件系统不支持时退回普通替换。
     */
    private void moveIntoPlace(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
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
