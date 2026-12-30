package cn.com.vastbase.vastcortex.agent.usage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公开 Run 审计 id 按 API Key 隔离且不超过列长。
 */
class AgentRunAuditIdsTest {

    @Test
    void differentKeysDoNotShareNamespacedRunId() {
        String left = AgentRunAuditIds.forPublicCall("key-a", "user-1", "run-1");
        String right = AgentRunAuditIds.forPublicCall("key-b", "user-1", "run-1");
        assertEquals("key-a__user-1__run-1", left);
        assertNotEquals(left, right);
    }

    @Test
    void differentEndUsersUnderSameKeyDoNotShareNamespacedRunId() {
        String left = AgentRunAuditIds.forPublicCall("key-a", "user-1", "run-1");
        String right = AgentRunAuditIds.forPublicCall("key-a", "user-2", "run-1");
        assertEquals("key-a__user-1__run-1", left);
        assertEquals("key-a__user-2__run-1", right);
        assertNotEquals(left, right);
    }

    @Test
    void longClientIdStaysWithinColumnLength() {
        String client = "r".repeat(128);
        String namespaced = AgentRunAuditIds.forPublicCall("api-key-id-0123456789", "end-user-1", client);
        assertTrue(namespaced.length() <= AgentRunAuditIds.RUN_ID_MAX_LENGTH);
        assertTrue(namespaced.startsWith("api-key-id-0123456789__"));
    }
}
