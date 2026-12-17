package com.kl.agent.tool.basic;

import java.util.Set;

/**
 * 工具文件路径白名单的统一来源。
 *
 * <p>计划校验器的 L3 策略、工具描述、运行期 PathGuard 都从这里取，避免多处各写一份。</p>
 */
public final class AllowedPaths {

    public static final String RUNS_DIR = "runs";
    public static final String DEMO_DIR = "data/demo";

    private AllowedPaths() {
    }

    /** 读取工具允许的目录（不带末尾 /）。 */
    public static String[] readDirs() {
        return new String[]{DEMO_DIR, RUNS_DIR};
    }

    /** 写入工具允许的目录（不带末尾 /）。 */
    public static String[] writeDirs() {
        return new String[]{RUNS_DIR};
    }

    /** 读取路径前缀（带末尾 /），供 L3 字符串前缀校验。 */
    public static Set<String> readPathPrefixes() {
        return Set.of(RUNS_DIR + "/", DEMO_DIR + "/");
    }

    /** 写入路径前缀（带末尾 /），供 L3 字符串前缀校验。 */
    public static Set<String> writePathPrefixes() {
        return Set.of(RUNS_DIR + "/");
    }
}
