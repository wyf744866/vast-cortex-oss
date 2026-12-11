package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexCryptoException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmCryptoServiceTest {

    private static final String MSG_INVALID_ENCODING =
            "Stored credential decryption failed (invalid ciphertext encoding)";
    private static final String MSG_CRYPTO_FAILURE =
            "Stored credential decryption failed (crypto-key mismatch or corrupt data)";

    @Test
    void encryptDecryptRoundtrip() {
        LlmCryptoService crypto = LlmCryptoService.withKey(validKey());
        String cipher = crypto.encrypt("sk-secret-123");
        assertNotEquals("sk-secret-123", cipher);
        assertEquals("sk-secret-123", crypto.decrypt(cipher));
    }

    @Test
    void ciphertextIsRandomizedPerCall() {
        LlmCryptoService crypto = LlmCryptoService.withKey(validKey());
        assertNotEquals(crypto.encrypt("same"), crypto.encrypt("same"));
    }

    @Test
    void emptyKeyRefused() {
        assertThrows(IllegalStateException.class, () -> LlmCryptoService.withKey(""));
    }

    @Test
    void wrongLengthKeyRefused() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        assertThrows(IllegalStateException.class, () -> LlmCryptoService.withKey(shortKey));
    }

    @Test
    void decryptWithMismatchedKeyFails() {
        LlmCryptoService a = LlmCryptoService.withKey(Base64.getEncoder().encodeToString(new byte[32]));
        LlmCryptoService b = LlmCryptoService.withKey(Base64.getEncoder().encodeToString(nonZeroBytes()));
        String cipher = a.encrypt("x");
        VastCortexCryptoException ex = assertThrows(VastCortexCryptoException.class, () -> b.decrypt(cipher));
        assertCryptoDecryptFailed(ex, MSG_CRYPTO_FAILURE);
    }

    @Test
    void decryptPlaintextWithHyphenFailsAsInvalidEncoding() {
        LlmCryptoService crypto = LlmCryptoService.withKey(validKey());
        VastCortexCryptoException ex = assertThrows(
                VastCortexCryptoException.class,
                () -> crypto.decrypt("sk-lf-not-ciphertext"));
        assertCryptoDecryptFailed(ex, MSG_INVALID_ENCODING);
        assertTrue(ex.getCause() instanceof IllegalArgumentException);
    }

    private static void assertCryptoDecryptFailed(VastCortexCryptoException ex, String expectedMessage) {
        assertEquals(VastCortexErrorCode.CRYPTO_DECRYPT_FAILED, ex.getErrorCode());
        assertEquals(expectedMessage, ex.getMessage());
    }

    private static String validKey() {
        return Base64.getEncoder().encodeToString(new byte[32]);
    }

    private static byte[] nonZeroBytes() {
        byte[] b = new byte[32];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) (i + 1);
        }
        return b;
    }
}
