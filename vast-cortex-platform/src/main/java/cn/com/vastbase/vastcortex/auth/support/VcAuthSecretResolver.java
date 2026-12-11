package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.auth.AuthSecretResolver;
import cn.com.vastbase.vastcortex.auth.entity.AuthSecret;
import cn.com.vastbase.vastcortex.auth.mapper.AuthSecretMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * 解析并落库 {@code vc_auth_secret} 中的密钥：配置优先 → 库内已有 → 首启随机生成。
 */
@Component
public class VcAuthSecretResolver implements AuthSecretResolver {

    private static final Logger log = LoggerFactory.getLogger(VcAuthSecretResolver.class);

    private final AuthSecretMapper authSecretMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    public VcAuthSecretResolver(AuthSecretMapper authSecretMapper) {
        this.authSecretMapper = authSecretMapper;
    }

    /**
     * @param rowId            表内固定 id（如 {@link AuthConstants#JWT_SECRET_ROW_ID}）
     * @param configured       配置项值；非空则优先
     * @param randomBytes      首启生成的随机字节数
     * @param configLabel      日志用配置名
     * @param envOverrideHint  日志用环境变量提示
     */
    @Override
    public String resolve(
            String rowId,
            String configured,
            int randomBytes,
            String configLabel,
            String envOverrideHint) {
        if (configured != null && !configured.isBlank()) {
            log.info("Using secret from configuration ({}).", configLabel);
            return configured.trim();
        }

        Optional<String> existing = findValue(rowId);
        if (existing.isPresent()) {
            log.info("Using secret '{}' loaded from database (vc_auth_secret).", rowId);
            return existing.get();
        }

        String generated = generateSecret(randomBytes);
        boolean inserted = insertIgnore(rowId, generated);
        if (inserted) {
            log.info("Generated and persisted secret '{}' to vc_auth_secret (first boot). "
                    + "Override with {} if you need a fixed secret across environments.",
                    rowId, envOverrideHint);
            return generated;
        }

        Optional<String> raced = findValue(rowId);
        if (raced.isPresent()) {
            log.info("Using secret '{}' loaded from database (persisted by concurrent instance).", rowId);
            return raced.get();
        }

        throw new IllegalStateException(
                "Failed to resolve secret '" + rowId
                        + "': configuration empty and database row missing after insert race.");
    }

    private Optional<String> findValue(String rowId) {
        AuthSecret row = authSecretMapper.selectById(rowId);
        if (row == null) {
            return Optional.empty();
        }
        String value = row.getSecretValue();
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value);
    }

    /**
     * 插入密钥；并发下另一实例已插入时返回 false（不抛错）。
     */
    private boolean insertIgnore(String rowId, String secretValue) {
        try {
            AuthSecret row = new AuthSecret();
            row.setId(rowId);
            row.setSecretValue(secretValue);
            return authSecretMapper.insert(row) > 0;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    private String generateSecret(int randomBytes) {
        byte[] bytes = new byte[randomBytes];
        secureRandom.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
