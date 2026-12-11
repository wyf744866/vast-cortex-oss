package cn.com.vastbase.vastcortex.common.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThreadUtilsTest {

    @AfterEach
    void clearLeftoverInterrupt() {
        Thread.interrupted();
    }

    @Test
    void clearInterruptFlagReturnsAndClears() {
        Thread.currentThread().interrupt();
        assertTrue(ThreadUtils.clearInterruptFlag());
        assertFalse(Thread.currentThread().isInterrupted());
        assertFalse(ThreadUtils.clearInterruptFlag());
    }

    @Test
    void restoreInterruptFlagSetsStatus() {
        assertFalse(Thread.currentThread().isInterrupted());
        ThreadUtils.restoreInterruptFlag();
        assertTrue(Thread.currentThread().isInterrupted());
    }

    @Test
    void sleepUninterruptiblyCompletesAndRestoresFlag() {
        Thread.currentThread().interrupt();
        long start = System.nanoTime();
        ThreadUtils.sleepUninterruptibly(Duration.ofMillis(30));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertTrue(elapsedMs >= 25L, "elapsedMs=" + elapsedMs);
        assertTrue(Thread.currentThread().isInterrupted());
    }

    @Test
    void sleepQuietlyReturnsFalseWhenInterrupted() throws Exception {
        Thread t = new Thread(() -> {
            assertFalse(ThreadUtils.sleepQuietly(Duration.ofSeconds(5)));
            assertTrue(Thread.currentThread().isInterrupted());
        }, "sleep-quietly-test");
        t.start();
        Thread.sleep(20);
        t.interrupt();
        t.join(Duration.ofSeconds(2).toMillis());
        assertFalse(t.isAlive());
    }

    @Test
    void awaitUninterruptiblyWaitsDespiteInterrupt() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean done = new AtomicBoolean(false);
        Thread waiter = new Thread(() -> {
            Thread.currentThread().interrupt();
            ThreadUtils.awaitUninterruptibly(latch);
            done.set(true);
            assertTrue(Thread.currentThread().isInterrupted());
        }, "await-uninterruptibly-test");
        waiter.start();
        Thread.sleep(30);
        assertFalse(done.get());
        latch.countDown();
        waiter.join(Duration.ofSeconds(2).toMillis());
        assertTrue(done.get());
    }

    @Test
    void getUninterruptiblyReturnsValueAndRestoresFlag() throws Exception {
        var exec = Executors.newSingleThreadExecutor();
        try {
            Future<String> future = exec.submit(() -> {
                Thread.sleep(40);
                return "ok";
            });
            Thread.currentThread().interrupt();
            assertEquals("ok", ThreadUtils.getUninterruptibly(future));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void getUninterruptiblyPropagatesExecutionException() {
        var exec = Executors.newSingleThreadExecutor();
        try {
            Future<String> future = exec.submit(() -> {
                throw new IllegalStateException("boom");
            });
            try {
                ThreadUtils.getUninterruptibly(future);
            } catch (ExecutionException e) {
                assertTrue(e.getCause() instanceof IllegalStateException);
                return;
            }
            throw new AssertionError("expected ExecutionException");
        } finally {
            exec.shutdownNow();
        }
    }
}
