package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 由当前 {@code password_hash} 派生 JWT 密码版本，避免把 BCrypt 全文写入 token。
 */
public final class PasswordVersion {

    private static final String SHA_256 = "SHA-256";

    private PasswordVersion() {
    }

    public static String of(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            byte[] hashed = digest.digest(passwordHash.getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(hashed);
            if (hex.length() <= AuthConstants.PASSWORD_VERSION_HEX_CHARS) {
                return hex;
            }
            return hex.substring(0, AuthConstants.PASSWORD_VERSION_HEX_CHARS);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
