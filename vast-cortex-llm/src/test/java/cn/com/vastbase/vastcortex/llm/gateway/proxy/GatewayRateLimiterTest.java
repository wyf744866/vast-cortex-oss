package cn.com.vastbase.vastcortex.llm.gateway.proxy;

import cn.com.vastbase.vastcortex.common.exception.VastCortexTooManyRequestsException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewayRateLimiterTest {

    @Test
    void disabledWhenLimitIsZero() {
        GatewayRateLimiter limiter = new GatewayRateLimiter();
        assertDoesNotThrow(() -> {
            for (int i = 0; i < 100; i++) {
                limiter.check("demo", 0);
            }
        });
    }

    @Test
    void rejectsWhenOverLimit() {
        GatewayRateLimiter limiter = new GatewayRateLimiter();
        limiter.check("demo", 2);
        limiter.check("demo", 2);
        assertThrows(VastCortexTooManyRequestsException.class, () -> limiter.check("demo", 2));
    }
}
