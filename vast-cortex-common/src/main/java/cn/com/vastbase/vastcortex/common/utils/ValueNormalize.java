package cn.com.vastbase.vastcortex.common.utils;

import java.time.Instant;

/**
 * 常见入参归一：空白串、分页上限、时间戳毫秒。
 */
public final class ValueNormalize {

    private ValueNormalize() {
    }

    /** blank → null；否则原串（不去 trim，避免改写有意空格）。 */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** blank → null；否则 trim 后的串。 */
    public static String blankToNullTrimmed(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    public static int clamp(int requested, int defaultLimit, int maxLimit) {
        if (requested <= 0) {
            return defaultLimit;
        }
        return Math.min(requested, maxLimit);
    }

    public static long toEpochMs(Instant instant) {
        return instant == null ? Instant.EPOCH.toEpochMilli() : instant.toEpochMilli();
    }
}
