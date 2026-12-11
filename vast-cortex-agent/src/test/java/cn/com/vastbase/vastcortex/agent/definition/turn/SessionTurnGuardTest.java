package cn.com.vastbase.vastcortex.agent.definition.turn;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTurnGuardTest {

    @Test
    void concurrentAcquireRejectedThenReleased() throws Exception {
        SessionTurnGuard guard = new SessionTurnGuard();
        AutoCloseable first = guard.acquire("slot-1");
        VastCortexConflictException conflict = assertThrows(
                VastCortexConflictException.class, () -> guard.acquire("slot-1"));
        assertTrue(conflict.getMessage().contains(SessionTurnGuard.ERROR_TURN_IN_PROGRESS));
        first.close();
        AutoCloseable second = assertDoesNotThrow(() -> guard.acquire("slot-1"));
        second.close();
    }
}
