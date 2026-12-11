package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginAttemptGuardTest {

    @Test
    void allowsUpToMaxThenThrows429() {
        LoginAttemptGuard guard = new LoginAttemptGuard();
        String key = "127.0.0.1";
        for (int i = 0; i < AuthConstants.LOGIN_MAX_ATTEMPTS_PER_WINDOW; i++) {
            assertDoesNotThrow(() -> guard.consumeOrThrow(key));
        }
        VastCortexException ex = assertThrows(VastCortexException.class, () -> guard.consumeOrThrow(key));
        assertEquals(VastCortexErrorCode.TOO_MANY_REQUESTS, ex.getErrorCode());
    }

    @Test
    void differentKeysAreIndependent() {
        LoginAttemptGuard guard = new LoginAttemptGuard();
        for (int i = 0; i < AuthConstants.LOGIN_MAX_ATTEMPTS_PER_WINDOW; i++) {
            guard.consumeOrThrow("10.0.0.1");
        }
        assertDoesNotThrow(() -> guard.consumeOrThrow("10.0.0.2"));
    }
}
