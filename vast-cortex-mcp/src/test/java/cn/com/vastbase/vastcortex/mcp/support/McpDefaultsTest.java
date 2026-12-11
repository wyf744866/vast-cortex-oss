package cn.com.vastbase.vastcortex.mcp.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpDefaultsTest {

    @Test
    void stdioRejected() {
        assertThrows(VastCortexBadRequestException.class, () -> McpDefaults.protocolOrDefault("stdio"));
    }

    @Test
    void httpAndSseAccepted() {
        assertEquals("http", McpDefaults.protocolOrDefault(null));
        assertEquals("sse", McpDefaults.protocolOrDefault("sse"));
    }

    @Test
    void descriptionBlankBecomesNull() {
        assertEquals(null, McpDefaults.descriptionOrNull(null));
        assertEquals(null, McpDefaults.descriptionOrNull("  "));
        assertEquals("DB 沙箱", McpDefaults.descriptionOrNull("  DB 沙箱  "));
    }

    @Test
    void descriptionTooLongRejected() {
        String tooLong = "x".repeat(McpDefaults.DESCRIPTION_MAX_CHARS + 1);
        assertThrows(VastCortexBadRequestException.class, () -> McpDefaults.descriptionOrNull(tooLong));
    }
}
