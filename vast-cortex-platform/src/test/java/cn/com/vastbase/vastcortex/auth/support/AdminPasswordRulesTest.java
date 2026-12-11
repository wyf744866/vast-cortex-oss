package cn.com.vastbase.vastcortex.auth.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPasswordRulesTest {

    @Test
    void minAndMaxUtf8ByteLimits() {
        assertEquals(6, AdminPasswordRules.MIN_UTF8_BYTES);
        assertEquals(72, AdminPasswordRules.MAX_UTF8_BYTES);
    }

    @Test
    void asciiWithinLimitIsValid() {
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid("newpass12"));
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid("a".repeat(6)));
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid("a".repeat(8)));
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid("a".repeat(72)));
    }

    @Test
    void twentyFourCjkCharsAreExactlyMaxUtf8Bytes() {
        String max = "测".repeat(24);
        assertEquals(24, max.length());
        assertEquals(72, AdminPasswordRules.utf8ByteLength(max));
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid(max));
    }

    @Test
    void twentyFiveCjkCharsExceedMaxUtf8BytesDespiteCharCount() {
        String tooLong = "测".repeat(25);
        assertEquals(25, tooLong.length());
        assertEquals(75, AdminPasswordRules.utf8ByteLength(tooLong));
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid(tooLong));
    }

    @Test
    void seventyThreeAsciiBytesRejected() {
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid("a".repeat(73)));
    }

    @Test
    void twoCjkCharsAreExactlyMinUtf8Bytes() {
        String min = "测测";
        assertEquals(2, min.length());
        assertEquals(6, AdminPasswordRules.utf8ByteLength(min));
        assertTrue(AdminPasswordRules.isUtf8ByteLengthValid(min));
    }

    @Test
    void shorterThanMinRejected() {
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid("a".repeat(5)));
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid("short"));
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid("测"));
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid(null));
        assertFalse(AdminPasswordRules.isUtf8ByteLengthValid(""));
    }
}
