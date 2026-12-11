package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeWriteSupportTest {

    @Test
    void failureBelowThresholdKeepsPreviousStatus() {
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "timeout");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.OK, 0, "{\"total\":1}", Instant.parse("2024-01-01T00:00:00Z"),
                attempt, true);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.OK);
        assertThat(decision.getFailures()).isEqualTo(1);
        assertThat(decision.getSummaryJson()).isEqualTo("{\"total\":1}");
        assertThat(decision.isAvailabilityFlipped()).isFalse();
        assertThat(decision.getLastOkAt()).isEqualTo(Instant.parse("2024-01-01T00:00:00Z"));
    }

    @Test
    void failureAtThresholdFlipsToUnavailable() {
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.AUTH_FAILED, "HTTP 401");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.OK, ProbeWriteSupport.PROBE_FAILURE_THRESHOLD - 1,
                "{\"total\":1}", Instant.parse("2024-01-01T00:00:00Z"),
                attempt, true);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.AUTH_FAILED);
        assertThat(decision.getFailures()).isEqualTo(ProbeWriteSupport.PROBE_FAILURE_THRESHOLD);
        assertThat(decision.isAvailabilityFlipped()).isTrue();
        assertThat(decision.getSummaryJson()).isEqualTo("{\"total\":1}");
    }

    @Test
    void successResetsFailuresAndFlipsBack() {
        ProbeAttempt attempt = ProbeAttempt.ok("{\"total\":2}");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.UNREACHABLE, 3, "{\"total\":1}",
                Instant.parse("2024-01-01T00:00:00Z"),
                attempt, true);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.OK);
        assertThat(decision.getFailures()).isZero();
        assertThat(decision.isAvailabilityFlipped()).isTrue();
        assertThat(decision.getSummaryJson()).isEqualTo("{\"total\":2}");
        assertThat(decision.getLastOkAt()).isNotNull();
    }

    @Test
    void successWhenAlreadyOkDoesNotFlip() {
        ProbeAttempt attempt = ProbeAttempt.ok("{\"total\":2}");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.OK, 0, "{\"total\":1}", Instant.parse("2024-01-01T00:00:00Z"),
                attempt, true);

        assertThat(decision.isAvailabilityFlipped()).isFalse();
    }

    @Test
    void gateRuntimeFalseNeverFlips() {
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "dialect");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.OK, ProbeWriteSupport.PROBE_FAILURE_THRESHOLD - 1,
                null, null, attempt, false);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.UNVERIFIED);
        assertThat(decision.isAvailabilityFlipped()).isFalse();
    }

    @Test
    void decideImmediatePersistsFailureWithoutDebounce() {
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "empty");
        ProbeWriteDecision decision = ProbeWriteSupport.decideImmediate(attempt);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
        assertThat(decision.getFailures()).isEqualTo(1);
        assertThat(decision.isAvailabilityFlipped()).isFalse();
    }

    @Test
    void unprobedFirstFailureFlipsImmediately() {
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "timeout");
        ProbeWriteDecision decision = ProbeWriteSupport.decide(
                ProbeStatus.UNPROBED, 0, null, null, attempt, true);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.UNREACHABLE);
        assertThat(decision.getFailures()).isEqualTo(1);
        assertThat(decision.isAvailabilityFlipped()).isTrue();
    }

    @Test
    void decideImmediateFailureKeepsPreviousOkSnapshot() {
        Instant lastOk = Instant.parse("2024-06-01T00:00:00Z");
        ProbeAttempt attempt = ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "timeout");
        ProbeWriteDecision decision = ProbeWriteSupport.decideImmediate(
                "{\"ok\":true}", lastOk, attempt);

        assertThat(decision.getStatus()).isEqualTo(ProbeStatus.UNREACHABLE);
        assertThat(decision.getSummaryJson()).isEqualTo("{\"ok\":true}");
        assertThat(decision.getLastOkAt()).isEqualTo(lastOk);
        assertThat(decision.getLastProbeAt()).isNotNull();
    }
}
