package cn.com.vastbase.vastcortex.agent.skill.load;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.Toolkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SkillToolGroupActivationTest {

    private static final String KNOWLEDGE_QA_SKILL = "knowledge-qa";
    private static final String KNOWLEDGE_QA_GROUP = "skill_knowledge_knowledge-qa";
    private static final String QA_GROUP_LABEL = "qa tools";

    @TempDir
    Path workspace;

    private static AgentProperties defaultProps(Path workspace) {
        AgentProperties properties = new AgentProperties();
        properties.setWorkspaceDir(workspace.toString());
        properties.setDefaultTenantId("default");
        return properties;
    }

    private static Session session(String sessionId) {
        AgentState state = AgentState.builder().sessionId(sessionId).userId("u").build();
        Agent agent = mock(Agent.class);
        when(agent.getAgentState()).thenReturn(state);
        RuntimeContext ctx = RuntimeContext.builder().agentState(state).build();
        return new Session(agent, state, ctx);
    }

    private static Toolkit knowledgeQaToolkit() {
        Toolkit toolkit = new Toolkit();
        toolkit.createSkillToolGroup(KNOWLEDGE_QA_GROUP, QA_GROUP_LABEL, false, KNOWLEDGE_QA_SKILL);
        return toolkit;
    }

    private static RuntimeContext contextWithFilter(Session session, SkillFilter filter) {
        return RuntimeContext.builder()
                .agentState(session.state())
                .put(SkillFilter.class, filter)
                .build();
    }

    private SkillToolGroupActivation activation(OverlaySkillCatalog catalog) {
        return new SkillToolGroupActivation(catalog, defaultProps(workspace), mockKnowledgeQaScope());
    }

    private static KnowledgeQaScopeService mockKnowledgeQaScope() {
        KnowledgeQaScopeService service = mock(KnowledgeQaScopeService.class);
        when(service.resolveEffectiveKeys()).thenReturn(Set.of());
        return service;
    }

    private static void stubKnowledgeQaView(OverlaySkillCatalog catalog) {
        OverlaySkillCatalog.SkillView view = mock(OverlaySkillCatalog.SkillView.class);
        when(catalog.getEffective(KNOWLEDGE_QA_SKILL, "default")).thenReturn(view);
        when(view.enabled()).thenReturn(true);
        when(view.metadata()).thenReturn(Map.of());
    }

    private record Session(Agent agent, AgentState state, RuntimeContext ctx) {}

    @Test
    void activateForSkillNameWritesSessionActivatedGroups() {
        Toolkit toolkit = knowledgeQaToolkit();
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(mock(AgentSkillRepository.class), null);

        Session session = session("s2");
        activation(catalog).activateForSkillName(toolkit, KNOWLEDGE_QA_SKILL, session.agent(), session.ctx());

        assertTrue(toolkit.getToolGroup(KNOWLEDGE_QA_GROUP).isActive());
        assertTrue(session.state().getToolContext().getActivatedGroups().contains(KNOWLEDGE_QA_GROUP));
    }

    @Test
    void activateAfterSkillLoadResolvesSkillIdToName() {
        AgentSkill knowledgeQa = mock(AgentSkill.class);
        when(knowledgeQa.getName()).thenReturn(KNOWLEDGE_QA_SKILL);
        when(knowledgeQa.getSkillId()).thenReturn("skill-knowledge-qa-id");
        when(knowledgeQa.getMetadata()).thenReturn(Map.of("knowledgeCorpora", List.of("faq")));
        AgentSkillRepository bundled = mock(AgentSkillRepository.class);
        when(bundled.getAllSkills()).thenReturn(List.of(knowledgeQa));
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        Toolkit toolkit = knowledgeQaToolkit();
        Session session = session("s3");
        RuntimeContext ctx = contextWithFilter(session, SkillFilter.only(KNOWLEDGE_QA_SKILL));
        activation(catalog).activateAfterSkillLoad(toolkit, ctx, session.agent(), "skill-knowledge-qa-id");

        assertTrue(toolkit.getToolGroup(KNOWLEDGE_QA_GROUP).isActive());
        assertTrue(session.state().getToolContext().getActivatedGroups().contains(KNOWLEDGE_QA_GROUP));
    }

    @Test
    void activateAfterSkillLoadUsesBundledKnowledgeQaSkill() throws Exception {
        AgentProperties properties = defaultProps(workspace);
        ClasspathSkillRepository bundled = new ClasspathSkillRepository(properties.getClasspathSkillsRoot());
        bundled.setWriteable(false);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        Toolkit toolkit = new Toolkit();
        toolkit.createToolGroup("knowledge_manual", "manual", false);
        KnowledgeQaScopeService scopeService = mock(KnowledgeQaScopeService.class);
        when(scopeService.resolveEffectiveKeys()).thenReturn(Set.of("manual"));
        Session session = session("s4");
        RuntimeContext ctx = contextWithFilter(session, SkillFilter.only(KNOWLEDGE_QA_SKILL));
        new SkillToolGroupActivation(catalog, properties, scopeService)
                .activateAfterSkillLoad(toolkit, ctx, session.agent(), KNOWLEDGE_QA_SKILL);

        assertTrue(toolkit.getToolGroup("knowledge_manual").isActive());
        assertNull(toolkit.getToolGroup(KNOWLEDGE_QA_GROUP));
    }

    @Test
    void activateAfterSkillLoadRespectsSkillFilter() throws Exception {
        AgentProperties properties = defaultProps(workspace);
        ClasspathSkillRepository bundled = new ClasspathSkillRepository(properties.getClasspathSkillsRoot());
        bundled.setWriteable(false);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        Toolkit toolkit = knowledgeQaToolkit();
        Session session = session("s5");
        RuntimeContext ctx = contextWithFilter(session, SkillFilter.only("other-skill"));
        new SkillToolGroupActivation(catalog, properties, mockKnowledgeQaScope())
                .activateAfterSkillLoad(toolkit, ctx, session.agent(), KNOWLEDGE_QA_SKILL);

        assertFalse(toolkit.getToolGroup(KNOWLEDGE_QA_GROUP).isActive());
        assertFalse(session.state().getToolContext().getActivatedGroups().contains(KNOWLEDGE_QA_GROUP));
    }

    @Test
    void probeKnowledgeQaActivatesScopeCorpusGroups() {
        Toolkit toolkit = new Toolkit();
        toolkit.createToolGroup("knowledge_manual", "manual", false);
        KnowledgeQaScopeService scopeService = mock(KnowledgeQaScopeService.class);
        when(scopeService.resolveEffectiveKeys()).thenReturn(Set.of("manual"));
        OverlaySkillCatalog catalog = mock(OverlaySkillCatalog.class);
        stubKnowledgeQaView(catalog);

        Session session = session("probe-scope");
        RuntimeContext ctx = contextWithFilter(session, SkillFilter.only(KNOWLEDGE_QA_SKILL));
        new SkillToolGroupActivation(catalog, defaultProps(workspace), scopeService)
                .activateAfterSkillLoad(toolkit, ctx, session.agent(), KNOWLEDGE_QA_SKILL);

        assertTrue(toolkit.getToolGroup("knowledge_manual").isActive());
        assertTrue(session.state().getToolContext().getActivatedGroups().contains("knowledge_manual"));
    }

    @Test
    void orchestratedSessionIgnoresKnowledgeQaScopeHook() {
        Toolkit toolkit = new Toolkit();
        toolkit.createToolGroup("knowledge_manual", "manual", false);
        KnowledgeQaScopeService scopeService = mock(KnowledgeQaScopeService.class);
        when(scopeService.resolveEffectiveKeys()).thenReturn(Set.of("manual"));
        OverlaySkillCatalog catalog = mock(OverlaySkillCatalog.class);
        stubKnowledgeQaView(catalog);

        Session session = session("orc");
        RuntimeContext ctx = RuntimeContext.builder()
                .agentState(session.state())
                .put(SkillFilter.class, SkillFilter.only(KNOWLEDGE_QA_SKILL))
                .put(AgentKnowledgeScope.class, new AgentKnowledgeScope(List.of("manual"), List.of()))
                .build();
        new SkillToolGroupActivation(catalog, defaultProps(workspace), scopeService)
                .activateAfterSkillLoad(toolkit, ctx, session.agent(), KNOWLEDGE_QA_SKILL);

        assertFalse(toolkit.getToolGroup("knowledge_manual").isActive());
        assertFalse(session.state().getToolContext().getActivatedGroups().contains("knowledge_manual"));
    }

    @Test
    void activateAfterSkillLoadUsesSiteDefaultTenantNotPublicSlotTenant() {
        AgentSkill runtimeSkill = mock(AgentSkill.class);
        when(runtimeSkill.getName()).thenReturn("ops-kb");
        when(runtimeSkill.getSkillId()).thenReturn("ops-kb");
        when(runtimeSkill.getMetadata()).thenReturn(Map.of(
                SkillMetadata.TENANT_ID_KEY, "default",
                "knowledgeCorpora", List.of("ops-faq")));
        AgentSkillRepository runtime = mock(AgentSkillRepository.class);
        when(runtime.getAllSkills()).thenReturn(List.of(runtimeSkill));
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(null, runtime);

        String opsGroup = "skill_knowledge_ops-kb";
        Toolkit toolkit = new Toolkit();
        toolkit.createSkillToolGroup(opsGroup, "ops tools", false, "ops-kb");

        Session session = session("s6");
        RuntimeContext ctx = RuntimeContext.builder()
                .agentState(session.state())
                .put(SkillFilter.class, SkillFilter.only("ops-kb"))
                .put(RuntimeContextAssembler.EXTRA_TENANT_ID, "other-tenant")
                .build();
        activation(catalog).activateAfterSkillLoad(toolkit, ctx, session.agent(), "ops-kb");

        assertTrue(toolkit.getToolGroup(opsGroup).isActive());
        assertTrue(session.state().getToolContext().getActivatedGroups().contains(opsGroup));
    }
}