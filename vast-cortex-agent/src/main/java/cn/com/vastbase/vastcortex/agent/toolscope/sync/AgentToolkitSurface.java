package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.skill.assemble.SkillToolGroupAssembler;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistryChangeType;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 语料变更后的工具面，按固定顺序刷新：
 * <ol>
 *   <li>宿主表：下次建壳要复制的 Skill 组与 {@code search_*}</li>
 *   <li>测一测壳：同样同步，再套 {@code tools.json}</li>
 *   <li>每只仍缓存的编排壳（CONSOLE / PUBLIC）：同样同步</li>
 * </ol>
 * 内置工具不在此处重裁：壳的 Toolkit 是建壳时的一次性深拷贝，语料与 Skill 组
 * 刷新只会增删 {@code search_*} 和 Skill 业务工具，动不到目录内的内置工具；
 * 编排壳的名单裁剪发生在建壳时（{@code BuiltinToolAssembly.retainSelected}）。
 * <p>
 * 刷新序列与 {@code AgentMcpBinder.syncShell} 对同一壳的挂载按 Toolkit 监视器互斥，
 * 避免一边拆组一边注册 MCP 工具；会话线程对工具名的读取仍是弱一致快照，
 * 只保证单个注册/移除原子。
 */
@Component
public class AgentToolkitSurface {

    private static final Logger log = LoggerFactory.getLogger(AgentToolkitSurface.class);

    private final HarnessSharedRuntime sharedRuntime;
    private final HarnessAgent probeAgent;
    private final AgentRuntimeRegistry runtimeRegistry;
    private final CorpusToolkitSync corpusToolkitSync;
    private final SkillToolGroupAssembler skillToolGroupAssembler;
    private final CorpusRegistry corpusRegistry;
    private final ToolkitScopeRefresher toolsFilterRefresher;

    public AgentToolkitSurface(
            HarnessSharedRuntime sharedRuntime,
            HarnessAgent probeAgent,
            AgentRuntimeRegistry runtimeRegistry,
            CorpusToolkitSync corpusToolkitSync,
            SkillToolGroupAssembler skillToolGroupAssembler,
            CorpusRegistry corpusRegistry,
            ToolkitScopeRefresher toolsFilterRefresher) {
        this.sharedRuntime = sharedRuntime;
        this.probeAgent = probeAgent;
        this.runtimeRegistry = runtimeRegistry;
        this.corpusToolkitSync = corpusToolkitSync;
        this.skillToolGroupAssembler = skillToolGroupAssembler;
        this.corpusRegistry = corpusRegistry;
        this.toolsFilterRefresher = toolsFilterRefresher;
    }

    public void refreshAfterCorpusChange(CorpusKey key, CorpusRegistryChangeType type) {
        boolean remove = type == CorpusRegistryChangeType.DELETED
                || type == CorpusRegistryChangeType.DISABLED;
        CorpusDefinition definition = null;
        if (!remove) {
            definition = corpusRegistry.find(key).orElse(null);
            if (definition == null) {
                log.warn("Corpus {} not found after {} event", key, type);
                return;
            }
        }
        refreshToolkit(sharedRuntime.toolkit(), key, remove, definition, false);
        refreshToolkit(probeAgent.getToolkit(), key, remove, definition, true);
        for (HarnessAgent agent : runtimeRegistry.cachedAgents()) {
            refreshToolkit(agent.getToolkit(), key, remove, definition, false);
        }
    }

    /**
     * 以 Toolkit 自身为监视器，与 {@code AgentMcpBinder.syncShell} 对齐。
     * 锁对象先落到局部变量，避免「Synchronization on method parameter」告警。
     */
    private void refreshToolkit(
            Toolkit toolkit,
            CorpusKey key,
            boolean remove,
            CorpusDefinition definition,
            boolean reapplyToolsJson) {
        Toolkit lock = Objects.requireNonNull(toolkit, "toolkit");
        synchronized (lock) {
            syncCorpus(lock, key, remove, definition);
            skillToolGroupAssembler.rebuild(lock);
            if (reapplyToolsJson) {
                toolsFilterRefresher.refresh(lock);
            }
        }
    }

    private void syncCorpus(Toolkit toolkit, CorpusKey key, boolean remove, CorpusDefinition definition) {
        if (remove) {
            corpusToolkitSync.unregisterCorpus(toolkit, key);
        } else {
            corpusToolkitSync.registerCorpus(toolkit, definition);
        }
    }
}
