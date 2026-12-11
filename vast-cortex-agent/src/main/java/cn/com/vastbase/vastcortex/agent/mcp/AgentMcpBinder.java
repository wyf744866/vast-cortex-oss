package cn.com.vastbase.vastcortex.agent.mcp;

import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.mcp.client.McpConnectionPlan;
import cn.com.vastbase.vastcortex.mcp.client.McpTransportFactory;
import cn.com.vastbase.vastcortex.mcp.event.RemoteMcpChangedEvent;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.agentscope.core.tool.mcp.McpTool;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 把会话选中的远程 MCP 挂到共享 Toolkit。
 * 建连参数来自 mcp 模块工厂；不借用平台 {@code McpClient} 已打开的会话。
 * 工具注册走 {@link McpSdkToolRegistrar}，不调用 AgentScope 2.0.3 的 {@code registerMcpClient}：
 * 后者仍按 {@code Tool.inputSchema(): JsonSchema} 编译，和 MCP SDK 2.1 的 Map 签名对不上。
 */
@Component
public class AgentMcpBinder {

    private static final Logger log = LoggerFactory.getLogger(AgentMcpBinder.class);

    /** register / remove 阻塞上限。建连在后台线程里用，不占请求线程。 */
    private static final Duration REGISTER_TIMEOUT = Duration.ofSeconds(60);

    /**
     * 对话线程愿意等建连的上限。正常握手远短于这个值，工具能赶上本轮；
     * 端点无响应时请求先继续，后台把这次尝试跑完。
     */
    private static final Duration REQUEST_ENSURE_WAIT = Duration.ofSeconds(10);

    /** 一次建连失败后，这段时间内不再占用请求线程重试。 */
    private static final Duration ENSURE_FAILURE_BACKOFF = Duration.ofSeconds(30);

    private final RemoteMcpService remoteMcpService;
    private final AgentDefinitionMapper definitionMapper;
    private final Toolkit toolkit;
    private final Duration requestEnsureWait;
    private final Duration failureBackoff;
    private final Object selectionLock = new Object();
    /** 同一 name 的检查、卸下、注册必须串行，避免并发 ensure 互相摘掉刚挂上的 client。 */
    private final Map<String, Object> nameLocks = new ConcurrentHashMap<>();
    private final Map<String, String> fingerprints = new ConcurrentHashMap<>();
    private final Map<String, Long> failedUntilMillis = new ConcurrentHashMap<>();
    private final Map<String, Inflight> inflight = new ConcurrentHashMap<>();
    private final Map<String, HeldClient> heldClients = new ConcurrentHashMap<>();
    private final McpSdkToolRegistrar toolRegistrar = new McpSdkToolRegistrar();
    /** agent_id → 当前定义声明的 MCP name，用于定义变更时卸下不再被任何定义引用的 client。 */
    private final Map<String, List<String>> definitionSelections = new ConcurrentHashMap<>();
    /** 并行建连；池大小与 mcps 上限对齐，避免无界扩线程。 */
    private final ExecutorService registerExecutor = Executors.newFixedThreadPool(
            AgentDefinitionConstants.MCPS_MAX_ITEMS, new RegisterThreadFactory());

    @Autowired
    public AgentMcpBinder(
            RemoteMcpService remoteMcpService,
            HarnessSharedRuntime sharedRuntime,
            AgentDefinitionMapper definitionMapper) {
        this(remoteMcpService, sharedRuntime, REQUEST_ENSURE_WAIT, ENSURE_FAILURE_BACKOFF, definitionMapper);
    }

    /** 单测不预热定义名单。 */
    public AgentMcpBinder(RemoteMcpService remoteMcpService, HarnessSharedRuntime sharedRuntime) {
        this(remoteMcpService, sharedRuntime, REQUEST_ENSURE_WAIT, ENSURE_FAILURE_BACKOFF, null);
    }

    AgentMcpBinder(
            RemoteMcpService remoteMcpService,
            HarnessSharedRuntime sharedRuntime,
            Duration requestEnsureWait,
            Duration failureBackoff) {
        this(remoteMcpService, sharedRuntime, requestEnsureWait, failureBackoff, null);
    }

    private AgentMcpBinder(
            RemoteMcpService remoteMcpService,
            HarnessSharedRuntime sharedRuntime,
            Duration requestEnsureWait,
            Duration failureBackoff,
            AgentDefinitionMapper definitionMapper) {
        this.remoteMcpService = remoteMcpService;
        this.definitionMapper = definitionMapper;
        this.toolkit = sharedRuntime.toolkit();
        this.requestEnsureWait = requestEnsureWait;
        this.failureBackoff = failureBackoff;
    }

    /**
     * 重启后内存名单是空的，会话 {@code ensure} 挂上的 client 在定义改名单时算不出该卸谁。
     * 启动时按库中定义登记一次，之后沿用 {@link #syncDefinition} 的差量卸载。
     */
    @PostConstruct
    void loadDefinitionSelections() {
        if (definitionMapper == null) {
            return;
        }
        List<AgentDefinition> rows = definitionMapper.selectList(null);
        if (rows == null || rows.isEmpty()) {
            return;
        }
        synchronized (selectionLock) {
            for (AgentDefinition row : rows) {
                if (row == null || row.getId() == null || row.getId().isBlank()) {
                    continue;
                }
                definitionSelections.put(row.getId(), mcpNamesOf(row));
            }
        }
        log.info("loaded mcp selections for {} agent definition(s)", definitionSelections.size());
    }

    @PreDestroy
    void shutdownRegisterExecutor() {
        registerExecutor.shutdown();
    }

    /**
     * 定义保存或删除后按新名单调整共享 Toolkit：新 name 尝试注册，不再被任何定义引用的 name 卸下。
     */
    public void syncDefinition(String agentId, List<String> names) {
        if (agentId == null || agentId.isBlank()) {
            return;
        }
        List<String> next = names == null ? List.of() : List.copyOf(names);
        List<String> dropped = new ArrayList<>();
        synchronized (selectionLock) {
            List<String> previous = definitionSelections.get(agentId);
            definitionSelections.put(agentId, next);
            if (previous != null) {
                for (String name : previous) {
                    if (!selectedByAnyDefinition(name)) {
                        dropped.add(name);
                    }
                }
            }
        }
        for (String name : dropped) {
            invalidate(name);
        }
        schedule(next);
    }

    /**
     * 确保名单中的 MCP 已注册。已挂上的立刻返回；正在建连的最多再等 {@link #requestEnsureWait}。
     * 超时后请求继续，后台把这次尝试做完。失败在 {@link #failureBackoff} 内不再重试。
     */
    public void ensure(List<String> names) {
        await(schedule(names));
    }

    private List<Inflight> schedule(List<String> names) {
        List<Inflight> waiting = new ArrayList<>();
        if (names == null || names.isEmpty()) {
            return waiting;
        }
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            Inflight attempt = start(name.trim());
            if (attempt == null || attempt.requestReleased || attempt.future.isDone()) {
                continue;
            }
            waiting.add(attempt);
        }
        return waiting;
    }

    private Inflight start(String name) {
        Inflight created;
        synchronized (lockFor(name)) {
            if (fingerprints.containsKey(name) || inFailureBackoff(name)) {
                return null;
            }
            Inflight existing = inflight.get(name);
            if (existing != null) {
                return existing;
            }
            created = new Inflight();
            inflight.put(name, created);
        }
        registerExecutor.execute(() -> {
            try {
                ensureQuietly(name, created);
                created.future.complete(null);
            } finally {
                inflight.remove(name, created);
            }
        });
        return created;
    }

    private void await(List<Inflight> waiting) {
        if (waiting.isEmpty()) {
            return;
        }
        CompletableFuture<?>[] futures = new CompletableFuture<?>[waiting.size()];
        for (int i = 0; i < waiting.size(); i++) {
            futures[i] = waiting.get(i).future;
        }
        try {
            CompletableFuture.allOf(futures).get(requestEnsureWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            markReleased(waiting);
            log.info(
                    "mcp ensure still in progress after {} ms, request continues",
                    requestEnsureWait.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            markReleased(waiting);
        } catch (ExecutionException ex) {
            log.warn("mcp ensure failed while waiting", ex.getCause());
        }
    }

    private static void markReleased(List<Inflight> waiting) {
        for (Inflight attempt : waiting) {
            attempt.requestReleased = true;
        }
    }

    /**
     * 壳的 Toolkit 是共享表的副本，而且可能早于 MCP 登记。把共享 Toolkit 上还在的 {@link McpTool}
     * 补回这只壳，壳上已经卸掉的 MCP 工具同时摘掉。
     * <p>
     * 与语料热更新扇出（{@code AgentToolkitSurface}）对同一壳的拆组建组按 Toolkit 监视器互斥。
     */
    public void syncShell(Toolkit shell) {
        if (shell == null || shell == toolkit) {
            return;
        }
        synchronized (shell) {
            List<String> shellNames = new ArrayList<>(shell.getToolNames());
            for (String name : shellNames) {
                AgentTool onShell = shell.getTool(name);
                if (!(onShell instanceof McpTool)) {
                    continue;
                }
                AgentTool live = toolkit.getTool(name);
                if (live != onShell) {
                    shell.removeTool(name);
                }
            }
            List<String> liveNames = new ArrayList<>(toolkit.getToolNames());
            for (String name : liveNames) {
                AgentTool live = toolkit.getTool(name);
                if (!(live instanceof McpTool)) {
                    continue;
                }
                if (shell.getTool(name) == null) {
                    shell.registerAgentTool(live);
                }
            }
        }
    }

    private void ensureQuietly(String name, Inflight attempt) {
        try {
            ensureOne(name, attempt);
        } catch (RuntimeException | Error e) {
            // NoSuchMethodError 这类 Error 若漏到 CompletableFuture 外，请求会一直等到注册超时。
            log.warn("mcp ensure failed, name={}", name, e);
        }
    }

    public void invalidate(String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        String trimmed = name.trim();
        HeldClient held;
        synchronized (lockFor(trimmed)) {
            fingerprints.remove(trimmed);
            failedUntilMillis.remove(trimmed);
            inflight.remove(trimmed);
            held = heldClients.remove(trimmed);
        }
        if (held != null) {
            for (String toolName : held.toolNames()) {
                toolkit.removeTool(toolName);
            }
            closeQuietly(held.wrapper());
        }
        try {
            toolkit.removeMcpClient(trimmed).block(REGISTER_TIMEOUT);
        } catch (RuntimeException e) {
            log.warn("mcp remove failed, name={}", trimmed, e);
        }
    }

    /**
     * 事务提交后再拆 client。删除回滚时登记还在，不能提前卸掉。
     * 没有事务时（例如单测直接调更新）立即执行。
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRemoteMcpChanged(RemoteMcpChangedEvent event) {
        if (event == null) {
            return;
        }
        invalidate(event.getPreviousName());
        String current = event.getName();
        if (current != null && !current.equals(event.getPreviousName())) {
            invalidate(current);
        }
    }

    private void ensureOne(String name, Inflight attempt) {
        synchronized (lockFor(name)) {
            // 变更靠 RemoteMcpChangedEvent → invalidate；已登记则热路径不查库。
            if (attempt != inflight.get(name) || fingerprints.containsKey(name) || inFailureBackoff(name)) {
                return;
            }
        }
        McpClientWrapper wrapper = null;
        List<String> toolNames;
        McpConnectionPlan plan;
        try {
            RemoteMcpEndpoint endpoint = remoteMcpService.requireEnabledByName(name);
            Duration timeout = Duration.ofSeconds(McpDefaults.timeoutOrDefault(endpoint.getTimeout()));
            plan = McpTransportFactory.plan(endpoint, timeout);
            wrapper = openClient(plan, name);
            toolNames = toolRegistrar.register(toolkit, name, wrapper, REGISTER_TIMEOUT);
        } catch (RuntimeException | Error e) {
            closeQuietly(wrapper);
            synchronized (lockFor(name)) {
                if (attempt == inflight.get(name)) {
                    failedUntilMillis.put(name, System.currentTimeMillis() + failureBackoff.toMillis());
                }
            }
            throw e;
        }
        synchronized (lockFor(name)) {
            if (attempt != inflight.get(name)) {
                closeQuietly(wrapper);
                for (String toolName : toolNames) {
                    toolkit.removeTool(toolName);
                }
                return;
            }
            heldClients.put(name, new HeldClient(wrapper, toolNames));
            fingerprints.put(name, plan.fingerprint());
            failedUntilMillis.remove(name);
        }
    }

    private boolean inFailureBackoff(String name) {
        Long until = failedUntilMillis.get(name);
        if (until == null) {
            return false;
        }
        if (until.longValue() <= System.currentTimeMillis()) {
            failedUntilMillis.remove(name, until);
            return false;
        }
        return true;
    }

    private static void closeQuietly(McpClientWrapper wrapper) {
        if (wrapper == null) {
            return;
        }
        try {
            wrapper.close();
        } catch (RuntimeException e) {
            log.warn("mcp client close failed, name={}", wrapper.getName(), e);
        }
    }

    private static final class Inflight {
        private final CompletableFuture<Void> future = new CompletableFuture<>();
        private volatile boolean requestReleased;
    }

    private static final class HeldClient {
        private final McpClientWrapper wrapper;
        private final List<String> toolNames;

        private HeldClient(McpClientWrapper wrapper, List<String> toolNames) {
            this.wrapper = wrapper;
            this.toolNames = toolNames;
        }

        private McpClientWrapper wrapper() {
            return wrapper;
        }

        private List<String> toolNames() {
            return toolNames;
        }
    }

    private Object lockFor(String name) {
        return nameLocks.computeIfAbsent(name, key -> new Object());
    }

    /** 测试可覆盖，避免单测真的去连远程 MCP。 */
    McpClientWrapper openClient(McpConnectionPlan plan, String name) {
        McpClientBuilder builder = McpClientBuilder.create(name);
        if (plan.sse()) {
            builder.sseTransport(plan.endpointUrl());
        } else {
            builder.streamableHttpTransport(plan.endpointUrl());
        }
        builder.headers(plan.headers());
        builder.timeout(plan.requestTimeout());
        builder.initializationTimeout(plan.requestTimeout());
        return builder.buildSync();
    }

    private static List<String> mcpNamesOf(AgentDefinition row) {
        AgentDefinitionConfig config = row.getConfigJson();
        if (config == null || config.mcps() == null) {
            return List.of();
        }
        return List.copyOf(config.mcps());
    }

    private boolean selectedByAnyDefinition(String name) {
        for (List<String> selected : definitionSelections.values()) {
            if (selected.contains(name)) {
                return true;
            }
        }
        return false;
    }

    /** 测试可见：当前已登记指纹的 server 名。 */
    List<String> registeredNames() {
        return new ArrayList<>(fingerprints.keySet());
    }

    private static final class RegisterThreadFactory implements ThreadFactory {
        private final AtomicInteger seq = new AtomicInteger();

        @Override
        public Thread newThread(@NotNull Runnable r) {
            Thread thread = new Thread(r, "mcp-register-" + seq.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
