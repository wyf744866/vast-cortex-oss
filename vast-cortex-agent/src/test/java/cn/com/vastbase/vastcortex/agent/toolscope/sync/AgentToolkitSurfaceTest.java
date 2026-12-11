package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.skill.assemble.SkillToolGroupAssembler;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistryChangeType;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 语料事件扇出：宿主表、测一测壳、缓存编排壳三层都同步；
 * 内置工具不随事件重裁（裁剪只在建壳时发生）。
 */
class AgentToolkitSurfaceTest {

    private final Toolkit hostToolkit = mock(Toolkit.class);
    private final Toolkit probeToolkit = mock(Toolkit.class);
    private final Toolkit orchestratedToolkit = mock(Toolkit.class);

    private final HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
    private final HarnessAgent probeAgent = mock(HarnessAgent.class);
    private final AgentRuntimeRegistry runtimeRegistry = mock(AgentRuntimeRegistry.class);
    private final CorpusToolkitSync corpusToolkitSync = mock(CorpusToolkitSync.class);
    private final SkillToolGroupAssembler skillToolGroupAssembler = mock(SkillToolGroupAssembler.class);
    private final CorpusRegistry corpusRegistry = mock(CorpusRegistry.class);
    private final ToolkitScopeRefresher toolsFilterRefresher = mock(ToolkitScopeRefresher.class);

    private AgentToolkitSurface surface;

    @BeforeEach
    void setUp() {
        when(sharedRuntime.toolkit()).thenReturn(hostToolkit);
        when(probeAgent.getToolkit()).thenReturn(probeToolkit);
        HarnessAgent orchestrated = mock(HarnessAgent.class);
        when(orchestrated.getToolkit()).thenReturn(orchestratedToolkit);
        when(orchestratedToolkit.getToolNames()).thenReturn(Set.of("read_file", "search_manual"));
        when(runtimeRegistry.cachedAgents()).thenReturn(List.of(orchestrated));
        surface = new AgentToolkitSurface(
                sharedRuntime,
                probeAgent,
                runtimeRegistry,
                corpusToolkitSync,
                skillToolGroupAssembler,
                corpusRegistry,
                toolsFilterRefresher);
    }

    @Test
    void corpusRegisteredFansOutToHostProbeAndCachedShells() {
        CorpusDefinition definition = manualDefinition();
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(definition));

        surface.refreshAfterCorpusChange(BundledCorpusKeys.MANUAL, CorpusRegistryChangeType.ENABLED);

        verify(corpusToolkitSync).registerCorpus(hostToolkit, definition);
        verify(corpusToolkitSync).registerCorpus(probeToolkit, definition);
        verify(corpusToolkitSync).registerCorpus(orchestratedToolkit, definition);
        verify(skillToolGroupAssembler, times(3)).rebuild(any(Toolkit.class));
        verify(toolsFilterRefresher, times(1)).refresh(probeToolkit);
        verify(toolsFilterRefresher, never()).refresh(hostToolkit);
        verify(toolsFilterRefresher, never()).refresh(orchestratedToolkit);
    }

    @Test
    void corpusDeletedUnregistersWithoutLookup() {
        surface.refreshAfterCorpusChange(BundledCorpusKeys.MANUAL, CorpusRegistryChangeType.DELETED);

        verify(corpusRegistry, never()).find(any());
        verify(corpusToolkitSync).unregisterCorpus(hostToolkit, BundledCorpusKeys.MANUAL);
        verify(corpusToolkitSync).unregisterCorpus(probeToolkit, BundledCorpusKeys.MANUAL);
        verify(corpusToolkitSync).unregisterCorpus(orchestratedToolkit, BundledCorpusKeys.MANUAL);
        verify(skillToolGroupAssembler, times(3)).rebuild(any(Toolkit.class));
    }

    @Test
    void missingCorpusAfterUpdateSkipsRefresh() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.empty());

        surface.refreshAfterCorpusChange(BundledCorpusKeys.MANUAL, CorpusRegistryChangeType.ENABLED);

        verify(corpusToolkitSync, never()).registerCorpus(any(), any());
        verify(skillToolGroupAssembler, never()).rebuild(any());
        verify(toolsFilterRefresher, never()).refresh(any());
    }

    @Test
    void orchestratedBuiltinToolsUntouchedByCorpusRefresh() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(manualDefinition()));

        surface.refreshAfterCorpusChange(BundledCorpusKeys.MANUAL, CorpusRegistryChangeType.ENABLED);

        verify(orchestratedToolkit, never()).removeTool(anyString());
        verify(orchestratedToolkit, never()).getTool(anyString());
    }

    private static CorpusDefinition manualDefinition() {
        return new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "manual",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of("target_version"),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false);
    }
}
