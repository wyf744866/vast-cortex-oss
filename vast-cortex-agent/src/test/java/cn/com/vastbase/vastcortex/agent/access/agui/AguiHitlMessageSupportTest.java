package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AguiHitlMessageSupportTest {

    @Test
    void parsePendingConfirmsFromAskingPayload() {
        String payload = JsonUtils.toJson(List.of(Map.of(
                "id", "call_1",
                "interruptId", "intr-1",
                "name", "execute",
                "input", Map.of("command", "ls"))));

        List<Map<String, Object>> pending = AguiHitlMessageSupport.parsePendingConfirms(
                "asking", AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE, payload);

        assertEquals(1, pending.size());
        assertEquals("intr-1", pending.get(0).get("interruptId"));
        assertEquals("execute", pending.get(0).get("name"));
        assertTrue(AguiHitlMessageSupport.isAwaitingConfirm("asking"));
        assertFalse(AguiHitlMessageSupport.shouldExposeErrorFields("asking"));
    }

    @Test
    void nonAskingDoesNotExposePending() {
        assertTrue(AguiHitlMessageSupport.parsePendingConfirms(
                "done", AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE, "[]").isEmpty());
        assertTrue(AguiHitlMessageSupport.shouldExposeErrorFields("error"));
    }

    @Test
    void awaitingConfirmOnlyExposedOnLatestMessage() {
        assertTrue(AguiHitlMessageSupport.shouldExposeAwaitingConfirm("asking", true));
        assertFalse(AguiHitlMessageSupport.shouldExposeAwaitingConfirm("asking", false));
        assertFalse(AguiHitlMessageSupport.shouldExposeAwaitingConfirm("done", true));
    }
}
