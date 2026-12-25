package cn.com.vastbase.vastcortex.agent.sandbox.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 Docker 内存写法（如 {@code 1g}、{@code 512m}）为字节数。
 */
public final class AgentSandboxMemory {

    private static final Pattern MEMORY_PATTERN =
            Pattern.compile("^([0-9]+)([kKmMgG])?$");

    private AgentSandboxMemory() {
    }

    /**
     * 将 Docker 内存上限解析为字节数。
     *
     * @param memoryLimit 如 {@code 1g}、{@code 512m}
     * @return 字节数
     */
    public static long toBytes(String memoryLimit) {
        if (memoryLimit == null || memoryLimit.isBlank()) {
            throw new VastCortexBadRequestException("sandbox.memory-limit is blank");
        }
        Matcher matcher = MEMORY_PATTERN.matcher(memoryLimit.trim());
        if (!matcher.matches()) {
            throw new VastCortexBadRequestException(
                    "sandbox.memory-limit must be a Docker memory value such as 1g or 512m");
        }
        long value = Long.parseLong(matcher.group(1));
        if (value <= 0L) {
            throw new VastCortexBadRequestException("sandbox.memory-limit must be positive");
        }
        String unit = matcher.group(2);
        if (unit == null) {
            return value;
        }
        return switch (unit.toLowerCase(Locale.ROOT)) {
            case "k" -> value * 1024L;
            case "m" -> value * 1024L * 1024L;
            case "g" -> value * 1024L * 1024L * 1024L;
            default -> throw new VastCortexBadRequestException(
                    "sandbox.memory-limit must be a Docker memory value such as 1g or 512m");
        };
    }
}
