package cn.com.vastbase.vastcortex.agent.toolscope.activate;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.agent.toolscope.sync.CorpusToolkitSync;
import cn.com.vastbase.vastcortex.agent.toolscope.sync.RemoteKnowledgeToolkitSync;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.service.BundledCorpusProvider;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeGroupActivatorTest {

    private Toolkit toolkit;
    private KnowledgeGroupActivator activator;
    private Agent agent;
    private AgentState state;

    @BeforeEach
    void setUp() {
        BundledCorpusProvider bundled = mock(BundledCorpusProvider.class);
        doNothing().when(bundled).ensureBundledCorporaLoaded();
        CorpusRegistry registry = mock(CorpusRegistry.class);
        CorpusDefinition manual = manualDefinition();
        CorpusDefinition disabledFaq = disabledFaq();
        when(registry.listEnabled()).thenReturn(List.of(manual));
        when(registry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(manual));
        when(registry.find(disabledFaq.key())).thenReturn(Optional.of(disabledFaq));

        toolkit = new Toolkit();
        new CorpusToolkitSync(bundled, registry, mock(KnowledgeRetrieve.class)).syncAll(toolkit);
        new RemoteKnowledgeToolkitSync(
                        mock(RemoteKnowledgeRetrieveService.class), mock(RemoteKnowledgeService.class))
                .sync(toolkit);

        activator = new KnowledgeGroupActivator(registry);
        state = AgentState.builder().sessionId("s").userId("u").build();
        agent = mock(Agent.class);
        when(agent.getAgentState()).thenReturn(state);
    }

    @Test
    void firstTurnExposesLocalToolInSchema() {
        AgentKnowledgeScope scope =
                new AgentKnowledgeScope(List.of("manual", "faq"), List.of());
        RuntimeContext ctx = contextWithScope(scope);

        activator.activate(agent, toolkit, ctx);

        List<String> groups = state.getToolContext().getActivatedGroups();
        assertTrue(groups.contains(CorpusToolConstants.corpusGroupName("manual")));
        assertFalse(groups.contains(CorpusToolConstants.corpusGroupName("faq")));
        List<ToolSchema> schemas = toolkit.getToolSchemas(groups);
        assertTrue(schemas.stream()
                .anyMatch(s -> CorpusToolConstants.toolNameForCorpus("manual").equals(s.getName())));
    }

    @Test
    void secondCallIsIdempotent() {
        AgentKnowledgeScope scope = new AgentKnowledgeScope(List.of("manual"), List.of());
        RuntimeContext ctx = contextWithScope(scope);

        activator.activate(agent, toolkit, ctx);
        int afterFirst = state.getToolContext().getActivatedGroups().size();
        activator.activate(agent, toolkit, ctx);
        assertEquals(afterFirst, state.getToolContext().getActivatedGroups().size());
    }

    @Test
    void remoteBindingsActivateRemoteGroup() {
        RemoteKnowledgeBinding binding = RemoteKnowledgeBinding.of(
                "rk-1", List.of(RemoteDatasetRef.of("d1", "Demo")));
        AgentKnowledgeScope scope = new AgentKnowledgeScope(List.of(), List.of(binding));
        RuntimeContext ctx = contextWithScope(scope);

        activator.activate(agent, toolkit, ctx);

        assertTrue(state.getToolContext().getActivatedGroups()
                .contains(AgentKnowledgeConstants.REMOTE_KNOWLEDGE_GROUP));
        assertTrue(toolkit.getToolGroup(AgentKnowledgeConstants.REMOTE_KNOWLEDGE_GROUP).isActive());
    }

    @Test
    void preCallActivationTargetsSessionSlotNotDefaultSlot() {
        AgentState defaultSlot = AgentState.builder().sessionId("default").build();
        AgentState sessionSlot = AgentState.builder().sessionId("s").userId("u").build();
        ReActAgent delegate = mock(ReActAgent.class);
        when(delegate.getAgentState()).thenReturn(defaultSlot);
        when(delegate.getAgentState("u", "s")).thenReturn(sessionSlot);
        HarnessAgent harness = mock(HarnessAgent.class);
        when(harness.getDelegate()).thenReturn(delegate);
        when(harness.getAgentState()).thenReturn(defaultSlot);
        RuntimeContext preCall = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .put(AgentKnowledgeScope.class, new AgentKnowledgeScope(List.of("manual"), List.of()))
                .build();

        RuntimeContext bound = activator.activate(harness, toolkit, preCall);

        String manualGroup = CorpusToolConstants.corpusGroupName("manual");
        assertTrue(sessionSlot.getToolContext().getActivatedGroups().contains(manualGroup));
        assertTrue(defaultSlot.getToolContext().getActivatedGroups().isEmpty());
        assertSame(sessionSlot, bound.getAgentState());
        verify(delegate).saveAgentState("u", "s");
    }

    @Test
    void skipsWhenNotOrchestrated() {
        RuntimeContext ctx = RuntimeContext.builder().agentState(state).userId("u").sessionId("s").build();
        activator.activate(agent, toolkit, ctx);
        assertTrue(state.getToolContext().getActivatedGroups().isEmpty());
    }

    private RuntimeContext contextWithScope(AgentKnowledgeScope scope) {
        return RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .agentState(state)
                .put(AgentKnowledgeScope.class, scope)
                .build();
    }

    private static CorpusDefinition manualDefinition() {
        return new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "manual",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false);
    }

    private static CorpusDefinition disabledFaq() {
        return new CorpusDefinition(
                cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey.of("faq"),
                "faq",
                "faq",
                CorpusOrigin.MANAGED,
                "faq",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                0,
                false,
                false);
    }
}