package cn.com.vastbase.vastcortex.llm.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LlmPropertiesTimeoutTest {

    @Test
    void defaultTimeouts() {
        LlmProperties props = new LlmProperties();
        assertEquals(Duration.ofSeconds(10), props.getConnectTimeout());
        assertEquals(Duration.ofMinutes(30), props.getReadTimeout());
        assertEquals(Duration.ofSeconds(10), props.getGatewayFailoverCooldown());
    }
}
