package cn.com.vastbase.vastcortex.agent.access;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PublicAgentIdentityTest {

    @Test
    void fromApiKeyBuildsTenantAndDefaultsEndUser() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", null);

        assertEquals("ak-1", identity.apiKeyId());
        assertEquals("key-ak-1", identity.tenantId());
        assertEquals(PublicAgentConstants.DEFAULT_END_USER_ID, identity.userId());
    }

    @Test
    void fromApiKeyUsesEndUserHeader() {
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey("ak-1", " alice ");

        assertEquals("alice", identity.userId());
    }

    @Test
    void rejectsEndUserContainingSeparator() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> PublicAgentIdentity.fromApiKey("ak-1", "a__b"));
    }

    @Test
    void rejectsOverlongEndUser() {
        String tooLong = "x".repeat(PublicAgentConstants.END_USER_ID_MAX_LENGTH + 1);
        assertThrows(
                VastCortexBadRequestException.class,
                () -> PublicAgentIdentity.fromApiKey("ak-1", tooLong));
    }

    @Test
    void rejectsBlankApiKeyId() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> PublicAgentIdentity.fromApiKey("  ", "alice"));
    }
}
