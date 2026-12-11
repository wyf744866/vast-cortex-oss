package cn.com.vastbase.vastcortex.common.utils;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 线程中断与阻塞等待辅助。
 * <p>
 * 阻塞类方法语义对齐 Guava {@code com.google.common.util.concurrent.Uninterruptibles}：
 * 一直等到完成或超时，过程中被中断则吞掉后重试，方法返回前恢复中断标志。
 * <p>
 * 注意与 Apache Commons {@code org.apache.commons.lang3.ThreadUtils} 不同——后者偏线程发现 /
 * {@code sleep}/{@code join} 包装；本类聚焦中断标志与不可中断等待。
 */
public final class ThreadUtils {

    private ThreadUtils() {
    }

    // ── 中断标志 ──────────────────────────────────────────────

    /**
     * 清除当前线程中断标志。
     * <p>
     * 用于任务已在业务层处理完取消、工作线程即将归还线程池的场景。
     * 不要用于仍需向上游传递中断的调用栈——那种情况用 {@link #restoreInterruptFlag()}。
     *
     * @return 调用前是否曾处于中断状态
     */
    public static boolean clearInterruptFlag() {
        return Thread.interrupted();
    }

    /**
     * 恢复当前线程中断标志（常见于捕获 {@link InterruptedException} 之后）。
     */
    public static void restoreInterruptFlag() {
        Thread.currentThread().interrupt();
    }

    // ── sleep ─────────────────────────────────────────────────

    /**
     * 不可中断睡眠。被中断时继续睡满时长，结束后恢复中断标志。
     */
    public static void sleepUninterruptibly(Duration duration) {
        sleepUninterruptibly(toNanosSaturated(duration), TimeUnit.NANOSECONDS);
    }

    /**
     * 不可中断睡眠。被中断时继续睡满时长，结束后恢复中断标志。
     */
    public static void sleepUninterruptibly(long sleepFor, TimeUnit unit) {
        Objects.requireNonNull(unit, "unit");
        boolean interrupted = false;
        try {
            long remainingNanos = unit.toNanos(sleepFor);
            long end = System.nanoTime() + remainingNanos;
            while (true) {
                try {
                    TimeUnit.NANOSECONDS.sleep(remainingNanos);
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    /**
     * 可中断睡眠；被中断时恢复标志并返回 {@code false}，不向外抛。
     * 对齐 Commons Lang {@code ThreadUtils.sleepQuietly}。
     *
     * @return {@code true} 睡满；{@code false} 被中断提前返回
     */
    public static boolean sleepQuietly(Duration duration) {
        Objects.requireNonNull(duration, "duration");
        try {
            long nanos = toNanosSaturated(duration);
            if (nanos <= 0L) {
                return true;
            }
            TimeUnit.NANOSECONDS.sleep(nanos);
            return true;
        } catch (InterruptedException e) {
            restoreInterruptFlag();
            return false;
        }
    }

    // ── CountDownLatch ────────────────────────────────────────

    /** 不可中断 {@link CountDownLatch#await()}。 */
    public static void awaitUninterruptibly(CountDownLatch latch) {
        Objects.requireNonNull(latch, "latch");
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    latch.await();
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    /**
     * 不可中断带超时 await。
     *
     * @return latch 是否已归零
     */
    public static boolean awaitUninterruptibly(CountDownLatch latch, Duration timeout) {
        return awaitUninterruptibly(latch, toNanosSaturated(timeout), TimeUnit.NANOSECONDS);
    }

    /**
     * 不可中断带超时 await。
     *
     * @return latch 是否已归零
     */
    public static boolean awaitUninterruptibly(CountDownLatch latch, long timeout, TimeUnit unit) {
        Objects.requireNonNull(latch, "latch");
        Objects.requireNonNull(unit, "unit");
        boolean interrupted = false;
        try {
            long remainingNanos = unit.toNanos(timeout);
            long end = System.nanoTime() + remainingNanos;
            while (true) {
                try {
                    return latch.await(remainingNanos, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    // ── join ──────────────────────────────────────────────────

    /** 不可中断 {@link Thread#join()}。 */
    public static void joinUninterruptibly(Thread toJoin) {
        Objects.requireNonNull(toJoin, "toJoin");
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    toJoin.join();
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    /** 不可中断带超时 join。 */
    public static void joinUninterruptibly(Thread toJoin, Duration timeout) {
        joinUninterruptibly(toJoin, toNanosSaturated(timeout), TimeUnit.NANOSECONDS);
    }

    /** 不可中断带超时 join。 */
    public static void joinUninterruptibly(Thread toJoin, long timeout, TimeUnit unit) {
        Objects.requireNonNull(toJoin, "toJoin");
        Objects.requireNonNull(unit, "unit");
        boolean interrupted = false;
        try {
            long remainingNanos = unit.toNanos(timeout);
            long end = System.nanoTime() + remainingNanos;
            while (true) {
                try {
                    TimeUnit.NANOSECONDS.timedJoin(toJoin, remainingNanos);
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    // ── Future.get ────────────────────────────────────────────

    /**
     * 不可中断 {@link Future#get()}。
     *
     * @throws ExecutionException 任务失败时原样抛出
     */
    public static <V> V getUninterruptibly(Future<V> future) throws ExecutionException {
        Objects.requireNonNull(future, "future");
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    return future.get();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    /**
     * 不可中断带超时 {@link Future#get(long, TimeUnit)}。
     *
     * @throws ExecutionException 任务失败时原样抛出
     * @throws TimeoutException   超时
     */
    public static <V> V getUninterruptibly(Future<V> future, Duration timeout)
            throws ExecutionException, TimeoutException {
        return getUninterruptibly(future, toNanosSaturated(timeout), TimeUnit.NANOSECONDS);
    }

    /**
     * 不可中断带超时 {@link Future#get(long, TimeUnit)}。
     *
     * @throws ExecutionException 任务失败时原样抛出
     * @throws TimeoutException   超时
     */
    public static <V> V getUninterruptibly(Future<V> future, long timeout, TimeUnit unit)
            throws ExecutionException, TimeoutException {
        Objects.requireNonNull(future, "future");
        Objects.requireNonNull(unit, "unit");
        boolean interrupted = false;
        try {
            long remainingNanos = unit.toNanos(timeout);
            long end = System.nanoTime() + remainingNanos;
            while (true) {
                try {
                    return future.get(remainingNanos, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        } finally {
            if (interrupted) {
                restoreInterruptFlag();
            }
        }
    }

    private static long toNanosSaturated(Duration duration) {
        Objects.requireNonNull(duration, "duration");
        try {
            return duration.toNanos();
        } catch (ArithmeticException e) {
            if (duration.isNegative()) {
                return Long.MIN_VALUE;
            }
            return Long.MAX_VALUE;
        }
    }
}
