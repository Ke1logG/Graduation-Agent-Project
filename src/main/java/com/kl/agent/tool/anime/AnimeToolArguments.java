package com.kl.agent.tool.anime;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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

    static Integer optionalBoundedIntOrNull(Map<String, Object> args,
                                            String name,
                                            int min,
                                            int max) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (value == null) {
            return null;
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

    static int optionalBoundedInt(Map<String, Object> args,
                                  String name,
                                  int defaultValue,
                                  int min,
                                  int max) {
        Integer value = optionalBoundedIntOrNull(args, name, min, max);
        return value == null ? defaultValue : value;
    }

    static String optionalString(Map<String, Object> args, String name) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(name + " 必须是非空字符串");
        }
        return text.trim();
    }

    static String optionalString(Map<String, Object> args,
                                 String name,
                                 String defaultValue) {
        String value = optionalString(args, name);
        return value == null ? defaultValue : value;
    }

    static BigDecimal optionalBigDecimal(Map<String, Object> args,
                                         String name,
                                         BigDecimal min,
                                         BigDecimal max) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (value == null) {
            return null;
        }

        BigDecimal result;
        if (value instanceof BigDecimal decimal) {
            result = decimal;
        } else if (value instanceof Number number) {
            result = new BigDecimal(number.toString());
        } else {
            throw new IllegalArgumentException(name + " 必须是数字");
        }

        if (result.compareTo(min) < 0 || result.compareTo(max) > 0) {
            throw new IllegalArgumentException(
                    name + " 必须在 " + min + ".." + max + " 之间");
        }
        return result;
    }

    static List<Integer> requireIntList(Map<String, Object> args,
                                        String name,
                                        int minSize,
                                        int maxSize) {
        Objects.requireNonNull(args, "args");
        Object value = args.get(name);
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(name + " 必须是数组");
        }
        if (list.size() < minSize || list.size() > maxSize) {
            throw new IllegalArgumentException(
                    name + " 数量必须在 " + minSize + ".." + maxSize + " 之间");
        }

        List<Integer> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Number number)) {
                throw new IllegalArgumentException(name + " 中的 id 必须是数字");
            }
            int id = number.intValue();
            if (id <= 0) {
                throw new IllegalArgumentException(name + " 中的 id 必须大于 0");
            }
            result.add(id);
        }
        return List.copyOf(result);
    }

    static List<Integer> optionalIntList(Map<String, Object> args,
                                         String name,
                                         int maxSize) {
        Objects.requireNonNull(args, "args");
        if (args.get(name) == null) {
            return List.of();
        }
        return requireIntList(args, name, 1, maxSize);
    }
}
