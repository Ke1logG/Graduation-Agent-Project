package com.kl.agent.tool.basic;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * 基础工具的文件路径白名单。
 *
 * <p>只接受 workspace 下的相对路径，并且必须落在允许的前缀目录内；
 * 绝对路径、空路径和路径穿越都会被拒绝。</p>
 */
final class PathGuard {

    private final Path workspace;
    private final List<Path> allowedRoots;

    PathGuard(Path workspace, String... allowedPrefixes) {
        this.workspace = Objects.requireNonNull(workspace, "workspace")
                .toAbsolutePath()
                .normalize();
        this.allowedRoots = List.of(allowedPrefixes).stream()
                .map(prefix -> this.workspace.resolve(prefix).normalize())
                .toList();
    }

    /**
     * 把计划里的相对路径转换成实际文件路径。
     */
    Path resolve(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("path 不能为空");
        }

        Path relative;
        try {
            relative = Path.of(rawPath);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("非法路径: " + rawPath, e);
        }

        if (relative.isAbsolute()) {
            throw new IllegalArgumentException("不允许绝对路径: " + rawPath);
        }

        Path target = workspace.resolve(relative).normalize();
        // 必须落在白名单目录内，且不能恰好等于目录本身（必须是目录下的文件路径）
        boolean allowed = allowedRoots.stream().anyMatch(root ->
                target.startsWith(root) && !target.equals(root));
        if (!allowed) {
            throw new IllegalArgumentException("路径不在白名单内: " + rawPath);
        }
        return target;
    }
}
