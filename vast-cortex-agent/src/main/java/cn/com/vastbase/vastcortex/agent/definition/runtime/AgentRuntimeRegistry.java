package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import io.agentscope.harness.agent.HarnessAgent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 编排 Agent 运行时缓存：按 {@code (agentId, surface, AgentHarnessSpec)} 懒创建并复用
 * {@link HarnessAgent}。每个 {@code (agentId, surface)} 最多保留
 * {@link AgentDefinitionConstants#RUNTIME_SHELLS_PER_SURFACE_MAX} 个规格壳（LRU）；
 * 定义更新 {@link #reload} 驱逐缓存后，存量会话按各自快照规格再懒建壳。
 * <p>
 * 建壳与 {@code close} 均在桶锁外执行，避免长耗时 IO / quiescence 堵住同 surface 热路径；
 * 装壳后复查 bucket 仍在 map，防止与 {@link #reload}/{@link #discard} 竞态产生脱管壳。
 */
@Component
public class AgentRuntimeRegistry {

    private static final Logger log = LoggerFactory.getLogger(AgentRuntimeRegistry.class);

    private final ConcurrentMap<SurfaceKey, SurfaceBucket> buckets = new ConcurrentHashMap<>();
    private final HarnessSharedRuntime sharedRuntime;
    private final AgentDefinitionMapper definitionMapper;
    private final AgentProperties agentProperties;
    private final AgentSandboxFilesystemFactory sandboxFilesystemFactory;

    public AgentRuntimeRegistry(
            HarnessSharedRuntime sharedRuntime,
            AgentDefinitionMapper definitionMapper) {
        this(sharedRuntime, definitionMapper, new AgentProperties(), null);
    }

    public AgentRuntimeRegistry(
            HarnessSharedRuntime sharedRuntime,
            AgentDefinitionMapper definitionMapper,
            AgentProperties agentProperties) {
        this(sharedRuntime, definitionMapper, agentProperties, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AgentRuntimeRegistry(
            HarnessSharedRuntime sharedRuntime,
            AgentDefinitionMapper definitionMapper,
            AgentProperties agentProperties,
            AgentSandboxFilesystemFactory sandboxFilesystemFactory) {
        this.sharedRuntime = sharedRuntime;
        this.definitionMapper = definitionMapper;
        this.agentProperties = agentProperties;
        this.sandboxFilesystemFactory = sandboxFilesystemFactory;
    }

    /**
     * 获取（或懒创建）控制台面编排壳，规格取自当前定义行。
     */
    public HarnessAgent get(String agentId) {
        return get(agentId, AgentRuntimeSurface.CONSOLE);
    }

    /**
     * 获取（或懒创建）指定表面的编排壳，规格取自当前定义行。
     */
    public HarnessAgent get(String agentId, AgentRuntimeSurface surface) {
        String id = normalizeAgentId(agentId);
        AgentRuntimeSurface resolved = resolveSurface(surface);
        AgentDefinition row = requireDefinition(id);
        return getOrCreate(id, resolved, harnessSpecFrom(row.getConfigJson()));
    }

    /**
     * 按会话快照建壳规格取壳；定义行须仍存在。
     */
    public HarnessAgent get(
            String agentId, AgentRuntimeSurface surface, AgentHarnessSpec harnessSpec) {
        Objects.requireNonNull(harnessSpec, "harnessSpec");
        String id = normalizeAgentId(agentId);
        AgentRuntimeSurface resolved = resolveSurface(surface);
        requireDefinition(id);
        return getOrCreate(id, resolved, harnessSpec);
    }

    /**
     * 定义配置变更后重建：驱逐并关闭该 agentId 下所有表面/规格的旧实例，
     * 下次 {@link #get} 再创建。工作区保留。
     */
    public void reload(String agentId) {
        String id = normalizeAgentId(agentId);
        evictAllSurfaces(id);
        log.info("reloaded agent runtime cache for agent_id={}", id);
    }

    /**
     * 定义删除：关掉缓存壳，并删掉 {@code {workspaceRoot}/agents/{agentId}}。
     */
    public void discard(String agentId) {
        String id = normalizeAgentId(agentId);
        reload(id);
        deleteWorkspace(id);
    }

    /** 测试/诊断：当前已缓存的 {@code agentId:surface}（同表面多规格只列一次）。 */
    public List<String> cachedAgentIds() {
        List<String> ids = new ArrayList<>();
        for (SurfaceKey key : buckets.keySet()) {
            SurfaceBucket bucket = buckets.get(key);
            if (bucket != null && bucket.hasAny()) {
                ids.add(key.agentId() + ":" + key.surface().name());
            }
        }
        return ids;
    }

    /** 热更新用：仍缓存的壳的快照（含 CONSOLE / PUBLIC 及多规格），不触发懒创建。 */
    public List<HarnessAgent> cachedAgents() {
        List<HarnessAgent> result = new ArrayList<>();
        for (SurfaceBucket bucket : buckets.values()) {
            bucket.collectAgents(result);
        }
        return result;
    }

    boolean isCached(String agentId) {
        return isCached(agentId, AgentRuntimeSurface.CONSOLE);
    }

    boolean isCached(String agentId, AgentRuntimeSurface surface) {
        String id = normalizeAgentId(agentId);
        AgentRuntimeSurface resolved = resolveSurface(surface);
        SurfaceBucket bucket = buckets.get(new SurfaceKey(id, resolved));
        return bucket != null && bucket.hasAny();
    }

    boolean isCached(String agentId, AgentRuntimeSurface surface, AgentHarnessSpec harnessSpec) {
        Objects.requireNonNull(harnessSpec, "harnessSpec");
        String id = normalizeAgentId(agentId);
        AgentRuntimeSurface resolved = resolveSurface(surface);
        SurfaceBucket bucket = buckets.get(new SurfaceKey(id, resolved));
        return bucket != null && bucket.contains(harnessSpec);
    }

    int cachedShellCount(String agentId, AgentRuntimeSurface surface) {
        String id = normalizeAgentId(agentId);
        AgentRuntimeSurface resolved = resolveSurface(surface);
        SurfaceBucket bucket = buckets.get(new SurfaceKey(id, resolved));
        return bucket == null ? 0 : bucket.size();
    }

    @PreDestroy
    public void destroy() {
        List<SurfaceKey> keys = new ArrayList<>(buckets.keySet());
        int closed = 0;
        for (SurfaceKey key : keys) {
            SurfaceBucket bucket = buckets.remove(key);
            if (bucket != null) {
                closed += bucket.closeAll(key.agentId());
            }
        }
        log.info("AgentRuntimeRegistry closed {} cached agents", closed);
    }

    /**
     * 缓存命中快路径；未命中则锁外建壳，装入后再确认 bucket 仍登记在 map。
     * 与 {@link #reload} 竞态时丢弃脱管壳并重试。
     */
    private HarnessAgent getOrCreate(
            String agentId, AgentRuntimeSurface surface, AgentHarnessSpec harnessSpec) {
        // 缓存命中也必须复核 Docker / 本地镜像，避免 rmi 后隐式 pull。
        if (sandboxFilesystemFactory != null) {
            sandboxFilesystemFactory.requireReady(harnessSpec);
        }
        SurfaceKey surfaceKey = new SurfaceKey(agentId, surface);
        for (; ; ) {
            SurfaceBucket bucket =
                    buckets.computeIfAbsent(surfaceKey, ignored -> new SurfaceBucket());
            HarnessAgent cached = bucket.getIfPresent(harnessSpec);
            if (cached != null) {
                return cached;
            }

            AgentDefinition row = definitionMapper.selectById(agentId);
            if (row == null) {
                evictAllSurfaces(agentId);
                throw new VastCortexNotFoundException("agent not found: " + agentId);
            }
            HarnessAgent created = create(agentId, surface, harnessSpec, row);

            List<HarnessAgent> toClose = new ArrayList<>();
            InstallResult installed = bucket.install(harnessSpec, created, toClose);
            if (buckets.get(surfaceKey) != bucket) {
                // reload/discard 已摘掉本 bucket：结果壳脱管，关掉后重走。
                if (installed.agent() != created) {
                    toClose.add(created);
                }
                toClose.add(installed.agent());
                closeAllQuietly(agentId, toClose);
                continue;
            }
            closeAllQuietly(agentId, toClose);
            if (installed.evicted()) {
                log.info(
                        "evicted LRU shell for agent_id={} remaining={}",
                        agentId,
                        bucket.size());
            }
            return installed.agent();
        }
    }

    private HarnessAgent create(
            String agentId,
            AgentRuntimeSurface surface,
            AgentHarnessSpec harnessSpec,
            AgentDefinition row) {
        Path workspace = sharedRuntime.orchestratedWorkspace(agentId);
        return sharedRuntime.createOrchestrated(
                agentId, resolveSysPrompt(row), workspace, harnessSpec, surface);
    }

    private static String normalizeAgentId(String agentId) {
        return AgentDefinitionSpec.normalizeAgentId(agentId);
    }

    private static AgentRuntimeSurface resolveSurface(AgentRuntimeSurface surface) {
        return AgentRuntimeSurface.orConsole(surface);
    }

    private AgentDefinition requireDefinition(String agentId) {
        AgentDefinition row = definitionMapper.selectById(agentId);
        if (row == null) {
            evictAllSurfaces(agentId);
            throw new VastCortexNotFoundException("agent not found: " + agentId);
        }
        return row;
    }

    private void evictAllSurfaces(String agentId) {
        for (AgentRuntimeSurface surface : AgentRuntimeSurface.values()) {
            SurfaceKey key = new SurfaceKey(agentId, surface);
            SurfaceBucket bucket = buckets.remove(key);
            if (bucket != null) {
                bucket.closeAll(agentId);
            }
        }
    }

    private AgentHarnessSpec harnessSpecFrom(AgentDefinitionConfig config) {
        return AgentHarnessSpec.from(
                config, agentProperties.getSandbox().resolvedDefaultImage());
    }

    private static String resolveSysPrompt(AgentDefinition row) {
        AgentDefinitionConfig config = row.getConfigJson();
        if (config == null || config.systemPrompt().isBlank()) {
            return AgentDefinitionConstants.DEFAULT_SYS_PROMPT;
        }
        return config.systemPrompt();
    }

    private void deleteWorkspace(String agentId) {
        Path workspace = sharedRuntime.orchestratedWorkspace(agentId);
        if (!isAgentWorkspace(agentId, workspace)) {
            log.warn("refuse to delete workspace for agent_id={}: {}", agentId, workspace);
            return;
        }
        if (!Files.exists(workspace)) {
            return;
        }
        try {
            Files.walkFileTree(workspace, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                        throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException error)
                        throws IOException {
                    if (error != null) {
                        throw error;
                    }
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
            log.info("deleted agent workspace for agent_id={}", agentId);
        } catch (IOException e) {
            log.warn("failed to delete workspace for agent_id={}: {}", agentId, e.toString());
        }
    }

    /** 只允许删 {@code agents/{agentId}} 这一层，避免 agentId 带路径时扫到工作区外面。 */
    private static boolean isAgentWorkspace(String agentId, Path workspace) {
        if (workspace == null) {
            return false;
        }
        Path normalized = workspace.toAbsolutePath().normalize();
        Path name = normalized.getFileName();
        Path parent = normalized.getParent();
        if (name == null || parent == null || parent.getFileName() == null) {
            return false;
        }
        return agentId.equals(name.toString())
                && AgentDefinitionConstants.WORKSPACE_AGENTS_DIR.equals(
                        parent.getFileName().toString());
    }

    private static void closeAllQuietly(String agentId, List<HarnessAgent> agents) {
        for (HarnessAgent agent : agents) {
            closeQuietly(agentId, agent);
        }
    }

    private static void closeQuietly(String agentId, HarnessAgent agent) {
        if (agent == null) {
            return;
        }
        try {
            agent.close();
        } catch (Exception e) {
            log.warn("failed to close HarnessAgent for agent_id={}: {}", agentId, e.toString());
        }
    }

    private record SurfaceKey(String agentId, AgentRuntimeSurface surface) {
        private SurfaceKey {
            Objects.requireNonNull(agentId, "agentId");
            Objects.requireNonNull(surface, "surface");
        }
    }

    private record InstallResult(HarnessAgent agent, boolean evicted) {
    }

    /**
     * 同一 {@code (agentId, surface)} 下按访问顺序缓存规格壳；超出上限 LRU 摘除，
     * {@code close} 由调用方在锁外执行。
     */
    private static final class SurfaceBucket {

        private final LinkedHashMap<AgentHarnessSpec, HarnessAgent> shells =
                new LinkedHashMap<>(8, 0.75f, true);

        private synchronized HarnessAgent getIfPresent(AgentHarnessSpec harnessSpec) {
            return shells.get(harnessSpec);
        }

        /**
         * 装入 {@code created}；若同规格已有壳则返回已有并把 {@code created} 放入
         * {@code toClose}。超出容量时把被淘汰壳追加到 {@code toClose}（不在锁内 close）。
         */
        private synchronized InstallResult install(
                AgentHarnessSpec harnessSpec,
                HarnessAgent created,
                List<HarnessAgent> toClose) {
            HarnessAgent existing = shells.get(harnessSpec);
            if (existing != null) {
                toClose.add(created);
                return new InstallResult(existing, false);
            }
            shells.put(harnessSpec, created);
            boolean evicted = false;
            while (shells.size() > AgentDefinitionConstants.RUNTIME_SHELLS_PER_SURFACE_MAX) {
                Iterator<Map.Entry<AgentHarnessSpec, HarnessAgent>> it =
                        shells.entrySet().iterator();
                Map.Entry<AgentHarnessSpec, HarnessAgent> eldest = it.next();
                it.remove();
                toClose.add(eldest.getValue());
                evicted = true;
            }
            return new InstallResult(created, evicted);
        }

        private synchronized boolean hasAny() {
            return !shells.isEmpty();
        }

        private synchronized boolean contains(AgentHarnessSpec harnessSpec) {
            return shells.containsKey(harnessSpec);
        }

        private synchronized int size() {
            return shells.size();
        }

        private synchronized void collectAgents(List<HarnessAgent> out) {
            out.addAll(shells.values());
        }

        private int closeAll(String agentId) {
            List<HarnessAgent> snapshot;
            synchronized (this) {
                snapshot = new ArrayList<>(shells.values());
                shells.clear();
            }
            closeAllQuietly(agentId, snapshot);
            return snapshot.size();
        }
    }
}
