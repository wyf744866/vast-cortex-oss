package cn.com.vastbase.vastcortex.agent.session.history.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinishReasonTest {

    @Test
    void onlyDoneIsNotFailed() {
        assertFalse(FinishReason.DONE.isFailed());
        assertFalse(FinishReason.ASKING.isFailed());
        assertTrue(FinishReason.ERROR.isFailed());
        assertTrue(FinishReason.TIMEOUT.isFailed());
        assertTrue(FinishReason.ABORTED.isFailed());
        assertTrue(FinishReason.ASKING.isAwaitingConfirm());
        assertFalse(FinishReason.DONE.isAwaitingConfirm());
    }

    @Test
    void wireValueFailedMapping() {
        assertFalse(FinishReason.isFailedWireValue("done"));
        assertFalse(FinishReason.isFailedWireValue("asking"));
        assertTrue(FinishReason.isFailedWireValue("error"));
        assertTrue(FinishReason.isFailedWireValue("timeout"));
        assertTrue(FinishReason.isFailedWireValue("aborted"));
        assertFalse(FinishReason.isFailedWireValue(null));
        assertFalse(FinishReason.isFailedWireValue(""));
        assertFalse(FinishReason.isFailedWireValue("unknown"));
        assertTrue(FinishReason.isAwaitingConfirmWireValue("asking"));
        assertFalse(FinishReason.isAwaitingConfirmWireValue("done"));
    }

    @Test
    void fromWireValue() {
        assertEquals(FinishReason.TIMEOUT, FinishReason.fromWireValue("timeout"));
        assertEquals(FinishReason.ASKING, FinishReason.fromWireValue("asking"));
        assertNull(FinishReason.fromWireValue("nope"));
    }
}
