package cn.com.vastbase.vastcortex.llm.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecretWriteGuardTest {

    @Test
    void keepsExistingWhenBlankOrMasked() {
        assertTrue(SecretWriteGuard.shouldKeepExisting(null));
        assertTrue(SecretWriteGuard.shouldKeepExisting(""));
        assertTrue(SecretWriteGuard.shouldKeepExisting("   "));
        assertTrue(SecretWriteGuard.shouldKeepExisting("****"));
        assertTrue(SecretWriteGuard.shouldKeepExisting("  ********  "));
        assertFalse(SecretWriteGuard.shouldKeepExisting("sk-live"));
    }

    @Test
    void normalizeIncomingDropsMaskAndBlank() {
        assertNull(SecretWriteGuard.normalizeIncoming(null));
        assertNull(SecretWriteGuard.normalizeIncoming("****"));
        assertNull(SecretWriteGuard.normalizeIncoming("********"));
        assertEquals("sk-live", SecretWriteGuard.normalizeIncoming("  sk-live  "));
    }
}
