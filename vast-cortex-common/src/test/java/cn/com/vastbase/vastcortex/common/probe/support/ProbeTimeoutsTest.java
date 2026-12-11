package cn.com.vastbase.vastcortex.common.probe.support;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeTimeoutsTest {

    @Test
    void isWithinMinReprobeIntervalTreatsNullAsDue() {
        assertThat(ProbeTimeouts.isWithinMinReprobeInterval(null)).isFalse();
    }

    @Test
    void isWithinMinReprobeIntervalSkipsRecentProbe() {
        Instant recent = Instant.now().minusSeconds(10);
        assertThat(ProbeTimeouts.isWithinMinReprobeInterval(recent)).isTrue();
    }

    @Test
    void isWithinMinReprobeIntervalAllowsStaleProbe() {
        Instant stale = Instant.now().minus(ProbeTimeouts.MIN_REPROBE_INTERVAL).minusSeconds(5);
        assertThat(ProbeTimeouts.isWithinMinReprobeInterval(stale)).isFalse();
    }
}
