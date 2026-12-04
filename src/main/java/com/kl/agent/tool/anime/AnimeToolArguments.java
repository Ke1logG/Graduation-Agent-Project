package com.kl.agent.tool.anime;

import java.util.Map;
import java.util.Objects;

/**
 * 动漫工具共用的参数校验。
 */
final class AnimeToolArguments {

    private AnimeToolArguments() {
    }

    static String requireString(Map<String, Object> args, String name) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " 必须是非空字符串");
        }
        return text.trim();
    }

    static int requirePositiveInt(Map<String, Object> args, String name) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(name + " 必须是数字");
        }
        int result = number.intValue();
        if (result <= 0) {
            throw new IllegalArgumentException(name + " 必须大于 0");
        }
        return result;
    }

    static int optionalBoundedInt(Map<String, Object> args,
                                  String name,
                                  int defaultValue,
                                  int min,
                                  int max) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(name + " 必须是数字");
        }
        int result = number.intValue();
        if (result < min || result > max) {
            throw new IllegalArgumentException(
                    name + " 必须在 " + min + ".." + max + " 之间");
        }
        return result;
    }
}
