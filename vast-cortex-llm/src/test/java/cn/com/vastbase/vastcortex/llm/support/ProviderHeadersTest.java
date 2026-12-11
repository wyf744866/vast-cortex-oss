package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProviderHeadersTest {

    @Test
    void normalizeForWriteRejectsAuthorization() {
        Map<String, String> incoming = Map.of("Authorization", "Bearer x");
        assertThrows(VastCortexBadRequestException.class, () -> ProviderHeaders.normalizeForWrite(incoming));
    }

    @Test
    void normalizeForWriteRejectsExpectAndContentType() {
        assertThrows(VastCortexBadRequestException.class,
                () -> ProviderHeaders.normalizeForWrite(Map.of("Expect", "100-continue")));
        assertThrows(VastCortexBadRequestException.class,
                () -> ProviderHeaders.normalizeForWrite(Map.of("Content-Type", "application/json")));
    }

    @Test
    void normalizeForWriteRejectsNonAsciiValue() {
        assertThrows(VastCortexBadRequestException.class,
                () -> ProviderHeaders.normalizeForWrite(Map.of("X-User-Name", "张三")));
    }

    @Test
    void normalizeForWriteRejectsControlCharsInValue() {
        assertThrows(VastCortexBadRequestException.class,
                () -> ProviderHeaders.normalizeForWrite(Map.of("X-Foo", "a\nb")));
    }

    @Test
    void normalizeForWriteRejectsCaseInsensitiveDuplicateKeys() {
        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("User-ID", "a");
        incoming.put("user-id", "b");
        assertThrows(VastCortexBadRequestException.class, () -> ProviderHeaders.normalizeForWrite(incoming));
    }

    @Test
    void normalizeForWriteAcceptsUserId() {
        Map<String, String> out = ProviderHeaders.normalizeForWrite(Map.of("User-ID", "xxx"));
        assertEquals("xxx", out.get("User-ID"));
    }

    @Test
    void normalizeForWriteEmptyReturnsEmptyMap() {
        assertEquals(Map.of(), ProviderHeaders.normalizeForWrite(null));
        assertEquals(Map.of(), ProviderHeaders.normalizeForWrite(Map.of()));
    }

    @Test
    void redactMasksSensitiveKeepsUserId() {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("X-Api-Token", "secret-value");
        raw.put("User-ID", "u1");
        Map<String, String> redacted = ProviderHeaders.redact(raw);
        assertEquals(SecretWriteGuard.PROVIDER_MASK, redacted.get("X-Api-Token"));
        assertEquals("u1", redacted.get("User-ID"));
    }

    @Test
    void redactNullReturnsEmptyMap() {
        assertEquals(Map.of(), ProviderHeaders.redact(null));
    }

    @Test
    void mergeForUpdateKeepsMaskedSecret() {
        Map<String, String> existing = Map.of("X-Api-Token", "secret-value", "User-ID", "old");
        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("X-Api-Token", SecretWriteGuard.PROVIDER_MASK);
        incoming.put("User-ID", "new");
        Map<String, String> merged = ProviderHeaders.mergeForUpdate(incoming, existing);
        assertEquals("secret-value", merged.get("X-Api-Token"));
        assertEquals("new", merged.get("User-ID"));
    }

    @Test
    void mergeForUpdateKeepsMaskedSecretAcrossCase() {
        Map<String, String> existing = Map.of("X-Api-Token", "secret-value");
        Map<String, String> incoming = Map.of("X-API-TOKEN", SecretWriteGuard.PROVIDER_MASK);
        Map<String, String> merged = ProviderHeaders.mergeForUpdate(incoming, existing);
        assertEquals("secret-value", merged.get("X-API-TOKEN"));
    }

    @Test
    void mergeForUpdateRejectsMaskedNewSensitiveKey() {
        Map<String, String> incoming = Map.of("X-Api-Token", SecretWriteGuard.PROVIDER_MASK);
        assertThrows(VastCortexBadRequestException.class,
                () -> ProviderHeaders.mergeForUpdate(incoming, Map.of()));
    }

    @Test
    void mergeForUpdateEmptyClears() {
        assertEquals(Map.of(), ProviderHeaders.mergeForUpdate(Map.of(), Map.of("User-ID", "x")));
    }

    @Test
    void fingerprintStableOrder() {
        Map<String, String> a = new LinkedHashMap<>();
        a.put("B", "2");
        a.put("A", "1");
        Map<String, String> b = Map.of("A", "1", "B", "2");
        assertEquals(ProviderHeaders.fingerprint(a), ProviderHeaders.fingerprint(b));
        assertTrue(ProviderHeaders.fingerprint(a).contains("A=1"));
    }

    @Test
    void mergeIntoOutboundAddsBearerAndCustom() {
        Map<String, String> headers = Map.of("User-ID", "xxx");
        Map<String, String> out = ProviderHeaders.mergeIntoOutbound(headers, "sk");
        assertEquals("Bearer sk", out.get("Authorization"));
        assertEquals("xxx", out.get("User-ID"));
    }

    @Test
    void mergeIntoOutboundEmptyReturnsEmptyMap() {
        assertEquals(Map.of(), ProviderHeaders.mergeIntoOutbound(null, null));
    }

    @Test
    void sanitizeForOutboundDropsReserved() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer forged");
        headers.put("Content-Type", "text/plain");
        headers.put("User-ID", "xxx");
        Map<String, String> out = ProviderHeaders.sanitizeForOutbound(headers);
        assertEquals(Map.of("User-ID", "xxx"), out);
    }

    @Test
    void copyOrEmptyDropsNullValues() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-ID", "xxx");
        headers.put("X-Foo", null);
        Map<String, String> out = ProviderHeaders.copyOrEmpty(headers);
        assertEquals(Map.of("User-ID", "xxx"), out);
    }

    @Test
    void copyOrEmptyAllNullValuesBecomesEmpty() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Foo", null);
        assertEquals(Map.of(), ProviderHeaders.copyOrEmpty(headers));
    }
}
