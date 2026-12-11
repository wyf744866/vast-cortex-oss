package cn.com.vastbase.vastcortex.llm.gateway.proxy;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class GatewayFailoverCooldownTest {

    @Test
    void preferAvailableSkipsCoolingUnlessAllCooling() {
        MutableClock clock = new MutableClock(Instant.parse("2026-09-11T00:00:00Z"));
        GatewayFailoverCooldown cooldown = new GatewayFailoverCooldown(Duration.ofSeconds(10), clock);
        ModelConfig primary = model("primary");
        ModelConfig fallback = model("fallback");
        List<ModelConfig> chain = List.of(primary, fallback);

        assertEquals(chain, cooldown.preferAvailable(chain));

        cooldown.mark("primary");
        List<ModelConfig> skipped = cooldown.preferAvailable(chain);
        assertEquals(1, skipped.size());
        assertEquals("fallback", skipped.get(0).getId());

        cooldown.mark("fallback");
        List<ModelConfig> allCooling = cooldown.preferAvailable(chain);
        assertEquals(chain, allCooling);
    }

    @Test
    void disabledWhenDurationNotPositive() {
        GatewayFailoverCooldown zero = new GatewayFailoverCooldown(Duration.ZERO, Clock.systemUTC());
        GatewayFailoverCooldown negative = new GatewayFailoverCooldown(Duration.ofSeconds(-1), Clock.systemUTC());
        ModelConfig primary = model("primary");
        List<ModelConfig> chain = List.of(primary);

        zero.mark("primary");
        negative.mark("primary");
        assertSame(chain, zero.preferAvailable(chain));
        assertSame(chain, negative.preferAvailable(chain));
    }

    @Test
    void expiresAtCooldownBoundary() {
        MutableClock clock = new MutableClock(Instant.parse("2026-09-11T00:00:00Z"));
        GatewayFailoverCooldown cooldown = new GatewayFailoverCooldown(Duration.ofSeconds(10), clock);
        ModelConfig primary = model("primary");
        ModelConfig fallback = model("fallback");
        List<ModelConfig> chain = List.of(primary, fallback);

        cooldown.mark("primary");
        clock.set(Instant.parse("2026-09-11T00:00:10Z"));
        List<ModelConfig> ordered = cooldown.preferAvailable(chain);
        assertEquals(2, ordered.size());
        assertEquals("primary", ordered.get(0).getId());
        assertEquals("fallback", ordered.get(1).getId());
    }

    private static ModelConfig model(String id) {
        ModelConfig config = new ModelConfig();
        config.setId(id);
        config.setModel(id);
        return config;
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @Test
    void springWiresLlmPropertiesConstructor() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.registerBean(LlmProperties.class, LlmProperties::new);
            ctx.registerBean(GatewayFailoverCooldown.class);
            ctx.refresh();
            assertNotNull(ctx.getBean(GatewayFailoverCooldown.class));
        }
    }
}
