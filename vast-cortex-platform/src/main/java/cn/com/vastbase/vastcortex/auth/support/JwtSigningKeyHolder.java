package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.config.AuthProperties;
import io.jsonwebtoken.security.Keys;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 启动期解析并持有 JWT HMAC 密钥；解析失败则阻止应用启动（fail-fast）。
 * <p>
 * 解析读 {@code vc_auth_secret}（Flyway V2 建表），须晚于数据库初始化，由
 * {@link DependsOnDatabaseInitialization} 保证（否则新库首启时表尚不存在）。
 */
@Component
@DependsOnDatabaseInitialization
public class JwtSigningKeyHolder {

    private static final String SHA_256 = "SHA-256";

    private final SecretKey secretKey;

    public JwtSigningKeyHolder(AuthProperties authProperties, VcAuthSecretResolver vcAuthSecretResolver) {
        String secret = vcAuthSecretResolver.resolve(
                AuthConstants.JWT_SECRET_ROW_ID,
                authProperties.getJwtSecret(),
                AuthConstants.JWT_SECRET_RANDOM_BYTES,
                "vast-cortex.auth.jwt-secret",
                "VAST_CORTEX_AUTH_JWT_SECRET");
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT signing secret resolved to blank");
        }
        this.secretKey = toHmacKey(secret);
    }

    public SecretKey getSecretKey() {
        return secretKey;
    }

    static SecretKey toHmacKey(String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < AuthConstants.JWT_SECRET_MIN_BYTES) {
            bytes = sha256(bytes);
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance(SHA_256).digest(input);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
