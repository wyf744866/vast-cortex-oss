package cn.com.vastbase.vastcortex.common.utils;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 业务主键 ID：服务端生成无连字符 UUID；客户端指定时校验字符集与长度。
 */
public final class IdUtils {

    /** 客户端自定义 ID 的最大长度。 */
    private static final int MAX_ID_LENGTH = 64;

    /** 客户端自定义 ID 的合法字符集：字母 / 数字 / 下划线 / 连字符。 */
    private static final Pattern ID_PATTERN =
            Pattern.compile("[A-Za-z0-9_-]{1," + MAX_ID_LENGTH + "}");

    private static final String DEFAULT_LABEL = "id";

    private IdUtils() {
    }

    /** 生成服务端 ID（UUID，去掉连字符）。 */
    public static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 解析业务 ID：入参为空则 {@link #newId()}；非空则 trim 后校验合规字符。
     */
    public static String resolve(String requested) {
        return resolve(requested, DEFAULT_LABEL);
    }

    /**
     * @param label 校验失败时用于错误文案（如 {@code jobId}）
     */
    public static String resolve(String requested, String label) {
        if (requested == null || requested.isBlank()) {
            return newId();
        }
        String trimmed = requested.trim();
        if (!ID_PATTERN.matcher(trimmed).matches()) {
            String name = label == null || label.isBlank() ? DEFAULT_LABEL : label;
            throw new VastCortexBadRequestException(
                    "Invalid " + name + ": must match [A-Za-z0-9_-]{1," + MAX_ID_LENGTH + "}");
        }
        return trimmed;
    }

    /**
     * 解析业务 ID：入参为空则 {@link #newId()}；非空则 trim 后原样返回，不做字符集校验。
     * 供无需格式约束的场景（如自定义 jobId）使用。
     */
    public static String resolveOrGenerate(String requested) {
        if (requested == null || requested.isBlank()) {
            return newId();
        }
        return requested.trim();
    }
}
