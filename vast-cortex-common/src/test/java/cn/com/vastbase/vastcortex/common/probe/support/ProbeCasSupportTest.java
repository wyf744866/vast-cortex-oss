package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeCasRow;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeCasSupportTest {

    @Test
    void writeWithCasRetriesUntilWriterSucceeds() {
        Instant updatedAt = Instant.parse("2024-06-01T00:00:00Z");
        FakeRow seed = new FakeRow(updatedAt, ProbeStatus.OK, 0, "{\"total\":1}", updatedAt);
        AtomicInteger writes = new AtomicInteger();
        AtomicBoolean flipped = new AtomicBoolean(false);

        ProbeCasSupport.writeWithCas(
                "id-1",
                seed,
                updatedAt,
                ProbeAttempt.ok("{\"total\":2}"),
                true,
                id -> Optional.of(seed),
                (id, expectedFailures, configUpdatedAt, decision) -> {
                    int n = writes.incrementAndGet();
                    return n >= 2;
                },
                () -> flipped.set(true),
                LoggerFactory.getLogger(ProbeCasSupportTest.class),
                "knowledge");

        assertThat(writes.get()).isEqualTo(2);
        assertThat(flipped.get()).isFalse();
    }

    @Test
    void writeWithCasAbandonsWhenConfigChanged() {
        Instant original = Instant.parse("2024-06-01T00:00:00Z");
        Instant changed = Instant.parse("2024-06-02T00:00:00Z");
        FakeRow seed = new FakeRow(original, ProbeStatus.OK, 0, null, original);
        FakeRow reloaded = new FakeRow(changed, ProbeStatus.OK, 0, null, original);
        AtomicInteger writes = new AtomicInteger();

        ProbeCasSupport.writeWithCas(
                "id-1",
                seed,
                original,
                ProbeAttempt.failure(ProbeStatus.UNREACHABLE, "down"),
                true,
                id -> Optional.of(reloaded),
                (id, expectedFailures, configUpdatedAt, decision) -> {
                    writes.incrementAndGet();
                    return false;
                },
                null,
                LoggerFactory.getLogger(ProbeCasSupportTest.class),
                "knowledge");

        // first attempt fails CAS → reload sees config change → abandon without further write
        assertThat(writes.get()).isEqualTo(1);
    }

    @Test
    void writeWithCasInvokesFlipCallback() {
        Instant updatedAt = Instant.parse("2024-06-01T00:00:00Z");
        FakeRow seed = new FakeRow(
                updatedAt, ProbeStatus.UNREACHABLE, 3, "{\"total\":1}", updatedAt);
        AtomicBoolean flipped = new AtomicBoolean(false);

        ProbeCasSupport.writeWithCas(
                "id-1",
                seed,
                updatedAt,
                ProbeAttempt.ok("{\"total\":2}"),
                true,
                id -> Optional.of(seed),
                (id, expectedFailures, configUpdatedAt, decision) -> true,
                () -> flipped.set(true),
                LoggerFactory.getLogger(ProbeCasSupportTest.class),
                "evaluation");

        assertThat(flipped.get()).isTrue();
    }

    private static final class FakeRow implements ProbeCasRow {
        private final Instant updatedAt;
        private final ConnectionProbeFields probe = new ConnectionProbeFields();

        private FakeRow(Instant updatedAt,
                        ProbeStatus status,
                        int failures,
                        String summary,
                        Instant lastOkAt) {
            this.updatedAt = updatedAt;
            probe.setProbeStatus(status);
            probe.setProbeFailures(failures);
            probe.setProbeSummary(summary);
            probe.setLastOkAt(lastOkAt);
        }

        @Override
        public Instant getUpdatedAt() {
            return updatedAt;
        }

        @Override
        public ConnectionProbeFields getProbe() {
            return probe;
        }
    }
}
