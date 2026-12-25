package cn.com.vastbase.vastcortex.agent.sandbox.probe;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 通过本机 {@code docker} CLI 执行只读探测。超时或找不到命令视为失败，不抛到启动路径。
 * stdout / stderr 分路排空，避免管道缓冲区塞满后与 {@code waitFor} 死锁。
 */
@Component
public class ProcessDockerCommandRunner implements DockerCommandRunner {

    private static final Logger logger = LoggerFactory.getLogger(ProcessDockerCommandRunner.class);
    static final long TIMEOUT_SECONDS = 5L;
    private static final int DRAIN_CORE_POOL_SIZE = 4;
    private static final int DRAIN_MAX_POOL_SIZE = 32;
    private static final long DRAIN_KEEP_ALIVE_SECONDS = 60L;
    private static final String DRAIN_THREAD_NAME_PREFIX = "docker-cli-drain-";

    private final ThreadPoolExecutor drainExecutor;

    public ProcessDockerCommandRunner() {
        this.drainExecutor = new ThreadPoolExecutor(
                DRAIN_CORE_POOL_SIZE,
                DRAIN_MAX_POOL_SIZE,
                DRAIN_KEEP_ALIVE_SECONDS,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                new DrainThreadFactory(),
                new ThreadPoolExecutor.AbortPolicy());
        this.drainExecutor.allowCoreThreadTimeOut(true);
    }

    @Override
    public DockerCommandResult run(List<String> command) {
        ProcessBuilder builder = new ProcessBuilder(command);
        // stdout 与 stderr 需分别回传，不能 redirectErrorStream 合并
        builder.redirectErrorStream(false);
        Process process = null;
        try {
            process = builder.start();
            Process started = process;
            Future<String> stdoutFuture =
                    drainExecutor.submit(() -> readQuietly(started.getInputStream()));
            Future<String> stderrFuture =
                    drainExecutor.submit(() -> readQuietly(started.getErrorStream()));
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new DockerCommandResult(-1, "", "docker command timed out", true);
            }
            return new DockerCommandResult(
                    process.exitValue(), stdoutFuture.get(), stderrFuture.get(), false);
        } catch (RejectedExecutionException e) {
            logger.debug("docker command drain pool rejected: {}", e.toString());
            destroyQuietly(process);
            return new DockerCommandResult(-1, "", "docker command drain pool exhausted", false);
        } catch (IOException e) {
            logger.debug("docker command failed to start: {}", e.toString());
            String message = e.getMessage() == null ? "docker unavailable" : e.getMessage();
            return new DockerCommandResult(-1, "", message, false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroyQuietly(process);
            return new DockerCommandResult(-1, "", "docker command interrupted", false);
        } catch (ExecutionException e) {
            logger.debug("docker command stream drain failed: {}", e.toString());
            destroyQuietly(process);
            return new DockerCommandResult(-1, "", "docker command stream drain failed", false);
        }
    }

    /**
     * 关闭排空线程池。探测 Bean 销毁或测试手工构造后均可调用。
     */
    @PreDestroy
    public void shutdown() {
        drainExecutor.shutdownNow();
    }

    private static String readQuietly(InputStream in) {
        try {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void destroyQuietly(Process process) {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
        }
    }

    /**
     * 为排空线程提供可读名称，便于 jstack 排查。
     */
    private static final class DrainThreadFactory implements ThreadFactory {

        private final AtomicInteger sequence = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, DRAIN_THREAD_NAME_PREFIX + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
