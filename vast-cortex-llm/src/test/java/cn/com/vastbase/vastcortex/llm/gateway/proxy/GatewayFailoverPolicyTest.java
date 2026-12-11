package cn.com.vastbase.vastcortex.llm.gateway.proxy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayFailoverPolicyTest {

    @Test
    void failoversOnServerErrorsAnd429() {
        assertFalse(GatewayFailoverPolicy.shouldFailover(200));
        assertFalse(GatewayFailoverPolicy.shouldFailover(400));
        assertFalse(GatewayFailoverPolicy.shouldFailover(401));
        assertFalse(GatewayFailoverPolicy.shouldFailover(403));
        assertTrue(GatewayFailoverPolicy.shouldFailover(429));
        assertTrue(GatewayFailoverPolicy.shouldFailover(500));
        assertTrue(GatewayFailoverPolicy.shouldFailover(503));
    }
}
