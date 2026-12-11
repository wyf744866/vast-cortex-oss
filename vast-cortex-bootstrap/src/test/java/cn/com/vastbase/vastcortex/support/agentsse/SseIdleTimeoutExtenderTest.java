package cn.com.vastbase.vastcortex.support.agentsse;

import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SseIdleTimeoutExtenderTest {

    @Test
    void successfulWriteSlidesDeadlineByIdleWindow() {
        long openedAtMs = 1_000L;
        long nowMs = openedAtMs + 120_000L;
        SseIdleTimeoutExtender extender = new SseIdleTimeoutExtender(
                null,
                openedAtMs,
                AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS,
                AgentSessionConstants.SSE_TURN_TIMEOUT_MS,
                new AtomicBoolean(false));
        assertEquals(
                120_000L + AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS,
                extender.nextTimeoutMs(nowMs));
    }

    @Test
    void clockGoingBackwardsKeepsFullIdleWindow() {
        SseIdleTimeoutExtender extender = new SseIdleTimeoutExtender(
                null,
                5_000L,
                AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS,
                AgentSessionConstants.SSE_TURN_TIMEOUT_MS,
                new AtomicBoolean(false));
        assertEquals(
                AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS,
                extender.nextTimeoutMs(1_000L));
    }

    @Test
    void idleExtensionDoesNotPassTurnBudget() {
        long openedAtMs = 10_000L;
        long nowMs = openedAtMs + 14L * 60L * 1000L;
        SseIdleTimeoutExtender extender = new SseIdleTimeoutExtender(
                null,
                openedAtMs,
                AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS,
                AgentSessionConstants.SSE_TURN_TIMEOUT_MS,
                new AtomicBoolean(false));
        assertEquals(
                AgentSessionConstants.SSE_TURN_TIMEOUT_MS,
                extender.nextTimeoutMs(nowMs));
    }

    @Test
    void customIdleWindowIsUsedForExtension() {
        long customIdleMs = 90_000L;
        SseIdleTimeoutExtender extender = new SseIdleTimeoutExtender(
                null,
                0L,
                customIdleMs,
                AgentSessionConstants.SSE_TURN_TIMEOUT_MS,
                new AtomicBoolean(false));
        assertEquals(30_000L + customIdleMs, extender.nextTimeoutMs(30_000L));
    }
}
