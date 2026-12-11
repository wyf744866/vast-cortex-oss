package cn.com.vastbase.vastcortex.controller;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程健康检查：只验主数据源连通，不含凭据、不查 default 别名。
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private static final String OK_MESSAGE = "ok";
    private static final int VALIDITY_TIMEOUT_SECONDS = 2;

    /**
     * 取连接墙钟上限。Hikari 默认 connectionTimeout=30s，池耗尽时 getConnection 会拖死
     * K8s 探针；此处独立收紧，避免误重启。
     */
    private static final Duration HEALTH_ACQUIRE_TIMEOUT = Duration.ofSeconds(2);

    private static final ExecutorService HEALTH_ACQUIRE_EXECUTOR =
            Executors.newCachedThreadPool(new ThreadFactory() {
                private final AtomicInteger seq = new AtomicInteger(1);

                @Override
                public Thread newThread(@NonNull Runnable r) {
                    Thread t = new Thread(r, "health-db-acquire-" + seq.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                }
            });

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping
    public ResponseEntity<Map<String, String>> health() {
        try {
            try (Connection c = acquireConnection()) {
                if (!c.isValid(VALIDITY_TIMEOUT_SECONDS)) {
                    log.warn("health check failed: database connection is not valid");
                    return down();
                }
                return ResponseEntity.ok(Map.of("message", OK_MESSAGE));
            }
        } catch (TimeoutException ex) {
            log.warn("health check failed: database connection acquire timeout");
            return down();
        } catch (Exception ex) {
            log.warn("health check failed: {}", ex.getMessage());
            return down();
        }
    }

    private static ResponseEntity<Map<String, String>> down() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("message", "database unavailable"));
    }

    private Connection acquireConnection() throws Exception {
        Future<Connection> future = HEALTH_ACQUIRE_EXECUTOR.submit(
                (Callable<Connection>) dataSource::getConnection);
        try {
            return future.get(HEALTH_ACQUIRE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw ex;
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof Exception e) {
                throw e;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(cause);
        }
    }
}
