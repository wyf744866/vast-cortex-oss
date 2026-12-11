package cn.com.vastbase.vastcortex.common.probe.support;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class ProbeAsyncSupportTest {

    @Test
    void submitSwallowsRejection() {
        Executor rejecting = command -> {
            throw new RejectedExecutionException("queue full");
        };
        AtomicBoolean ran = new AtomicBoolean(false);

        assertThatCode(() -> ProbeAsyncSupport.submit(rejecting, "t", () -> ran.set(true)))
                .doesNotThrowAnyException();
        assertThat(ran.get()).isFalse();
    }

    @Test
    void submitExclusiveSkipsWhenInFlight() throws InterruptedException {
        AtomicBoolean inFlight = new AtomicBoolean(false);
        AtomicInteger runs = new AtomicInteger(0);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        Executor sync = Runnable::run;

        Executor blocking = command -> new Thread(() -> {
            started.countDown();
            try {
                release.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            try {
                command.run();
            } finally {
                finished.countDown();
            }
        }).start();

        ProbeAsyncSupport.submitExclusive(inFlight, blocking, "sweep", runs::incrementAndGet);
        assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();

        ProbeAsyncSupport.submitExclusive(inFlight, sync, "sweep", runs::incrementAndGet);
        assertThat(runs.get()).isZero();

        release.countDown();
        assertThat(finished.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(runs.get()).isEqualTo(1);
        assertThat(inFlight.get()).isFalse();

        ProbeAsyncSupport.submitExclusive(inFlight, sync, "sweep", runs::incrementAndGet);
        assertThat(runs.get()).isEqualTo(2);
    }

    @Test
    void submitExclusiveClearsGateOnRejection() {
        AtomicBoolean inFlight = new AtomicBoolean(false);
        Executor rejecting = command -> {
            throw new RejectedExecutionException("queue full");
        };

        ProbeAsyncSupport.submitExclusive(inFlight, rejecting, "sweep", () -> {
        });
        assertThat(inFlight.get()).isFalse();
    }
}
