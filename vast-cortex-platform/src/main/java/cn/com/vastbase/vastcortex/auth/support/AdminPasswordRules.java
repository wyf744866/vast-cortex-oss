package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;

import java.nio.charset.StandardCharsets;

/**
 * 管理员密码规则的单一来源：UTF-8 字节长度、稳定错误键。
 * DTO 校验、服务端改密、前端常量应对齐此处。
 */
public final class AdminPasswordRules {

    /** 与 {@link AuthConstants#ADMIN_PASSWORD_MIN_LENGTH} 相同，UTF-8 字节。 */
    public static final int MIN_UTF8_BYTES = AuthConstants.ADMIN_PASSWORD_MIN_LENGTH;

    /** 与 {@link AuthConstants#ADMIN_PASSWORD_MAX_LENGTH} 相同，UTF-8 字节。 */
    public static final int MAX_UTF8_BYTES = AuthConstants.ADMIN_PASSWORD_MAX_LENGTH;

    /** 新密码 UTF-8 字节数不在 [{@link #MIN_UTF8_BYTES}, {@link #MAX_UTF8_BYTES}]。 */
    public static final String MESSAGE_LENGTH_INVALID = "password_length_invalid";

    /** 新密码与原密码相同。 */
    public static final String MESSAGE_UNCHANGED = "password_unchanged";

    /** 原密码不正确。 */
    public static final String MESSAGE_OLD_INCORRECT = "old_password_incorrect";

    private AdminPasswordRules() {
    }

    /**
     * {@code password} 的 UTF-8 字节数；{@code null} 视为 0。
     */
    public static int utf8ByteLength(String password) {
        if (password == null) {
            return 0;
        }
        return password.getBytes(StandardCharsets.UTF_8).length;
    }

    /**
     * 新密码是否满足最短/最长 UTF-8 字节限制（BCrypt 按字节截断，不能用 Java 字符数）。
     */
    public static boolean isUtf8ByteLengthValid(String password) {
        if (password == null) {
            return false;
        }
        int bytes = utf8ByteLength(password);
        return bytes >= MIN_UTF8_BYTES && bytes <= MAX_UTF8_BYTES;
    }
}
