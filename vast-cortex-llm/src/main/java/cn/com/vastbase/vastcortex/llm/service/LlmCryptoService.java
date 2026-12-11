package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.auth.AuthSecretResolver;
import cn.com.vastbase.vastcortex.common.exception.VastCortexCryptoException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * API Key 加解密（AES-256/GCM）。
 * <p>
 * 密钥经 {@link AuthSecretResolver} 解析（配置优先 → {@code vc_auth_secret} → 首启生成）；
 * 无 resolver 时回退 {@code vast-cortex.llm.crypto-key}。缺密钥或格式非法时 Bean 构造失败 → 启动失败。
 * <p>
 * 另有 private 测试构造器时，Spring 仍会看到「多构造器」；注入构造器必须标 {@link Autowired}，
 * 否则会退回无参实例化并报 No default constructor。
 */
@Service
@DependsOnDatabaseInitialization
public class LlmCryptoService {

    private static final Logger log = LoggerFactory.getLogger(LlmCryptoService.class);

    /** AES-256 密钥字节长度。 */
    private static final int KEY_BYTES = 32;
    /** GCM 认证标签位数。 */
    private static final int GCM_TAG_BITS = 128;
    /** GCM IV 字节长度。 */
    private static final int IV_BYTES = 12;

    private static final String REASON_INVALID_ENCODING = "invalid_encoding";
    private static final String REASON_CRYPTO_FAILURE = "crypto_failure";
    private static final String MSG_INVALID_ENCODING =
            "Stored credential decryption failed (invalid ciphertext encoding)";
    private static final String MSG_CRYPTO_FAILURE =
            "Stored credential decryption failed (crypto-key mismatch or corrupt data)";
    private static final String DECRYPT_FAIL_LOG =
            "API key decryption failed: reason={}, len={}, hasHyphen={}, cause={}";
    private static final String HYPHEN = "-";

    /** 与 platform AuthConstants.LLM_CRYPTO_SECRET_ROW_ID 对齐。 */
    private static final String LLM_CRYPTO_SECRET_ROW_ID = "llm-crypto";
    /** 与 platform AuthConstants.LLM_CRYPTO_SECRET_RANDOM_BYTES 对齐。 */
    private static final int LLM_CRYPTO_SECRET_RANDOM_BYTES = 32;

    private final SecretKey secretKey;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public LlmCryptoService(LlmProperties properties,
                            ObjectProvider<AuthSecretResolver> secretResolverProvider) {
        AuthSecretResolver resolver = secretResolverProvider.getIfAvailable();
        String encoded;
        if (resolver != null) {
            encoded = resolver.resolve(
                    LLM_CRYPTO_SECRET_ROW_ID,
                    properties.getCryptoKey(),
                    LLM_CRYPTO_SECRET_RANDOM_BYTES,
                    "vast-cortex.llm.crypto-key",
                    "VAST_CORTEX_LLM_CRYPTO_KEY");
        } else {
            encoded = properties.getCryptoKey();
        }
        this.secretKey = buildSecretKey(encoded);
    }

    private LlmCryptoService(SecretKey secretKey) {
        this.secretKey = secretKey;
    }

    /** 测试与显式装配：直接使用给定 Base64 密钥。 */
    public static LlmCryptoService withKey(String cryptoKeyBase64) {
        return new LlmCryptoService(buildSecretKey(cryptoKeyBase64));
    }

    private static SecretKey buildSecretKey(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw new IllegalStateException(
                    "vast-cortex.llm.crypto-key is required (Base64-encoded AES-256 key), "
                            + "or let platform persist to vc_auth_secret (id=llm-crypto).");
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(encoded.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("vast-cortex.llm.crypto-key must be valid Base64.", e);
        }
        if (keyBytes.length != KEY_BYTES) {
            throw new IllegalStateException(
                    "vast-cortex.llm.crypto-key must decode to " + KEY_BYTES
                            + " bytes (AES-256), got " + keyBytes.length + ".");
        }
        return new SecretKeySpec(keyBytes, "AES");
    }

    /** 明文 → Base64(IV || 密文+标签)。{@code null} 原样返回。 */
    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(cipherText, 0, out, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("API key encryption failed.", e);
        }
    }

    /** Base64(IV || 密文+标签) → 明文。空串原样返回；解密失败抛 {@link VastCortexCryptoException}（禁止静默）。 */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return "";
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            if (all.length <= IV_BYTES) {
                throw new IllegalArgumentException("ciphertext too short");
            }
            byte[] iv = Arrays.copyOfRange(all, 0, IV_BYTES);
            byte[] cipherText = Arrays.copyOfRange(all, IV_BYTES, all.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw decryptFailed(REASON_INVALID_ENCODING, MSG_INVALID_ENCODING, stored, e);
        } catch (GeneralSecurityException e) {
            throw decryptFailed(REASON_CRYPTO_FAILURE, MSG_CRYPTO_FAILURE, stored, e);
        }
    }

    private static VastCortexCryptoException decryptFailed(
            String reason, String message, String stored, Throwable cause) {
        int len = stored.length();
        boolean hasHyphen = stored.contains(HYPHEN);
        log.error(DECRYPT_FAIL_LOG, reason, len, hasHyphen, cause.toString(), cause);
        return new VastCortexCryptoException(message, cause);
    }
}
