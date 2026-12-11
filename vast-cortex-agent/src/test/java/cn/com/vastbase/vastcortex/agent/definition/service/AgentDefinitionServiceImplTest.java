package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentKnowledgeValidator;
import cn.com.vastbase.vastcortex.agent.definition.service.impl.AgentDefinitionServiceImpl;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentDefinitionServiceImplTest {

    private AgentDefinitionMapper mapper;
    private ModelConfigService modelConfigService;
    private OverlaySkillCatalog skillCatalog;
    private AgentRuntimeRegistry agentRuntimeRegistry;
    private RemoteMcpService remoteMcpService;
    private AgentDefinitionServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(AgentDefinitionMapper.class);
        modelConfigService = mock(ModelConfigService.class);
        skillCatalog = mock(OverlaySkillCatalog.class);
        agentRuntimeRegistry = mock(AgentRuntimeRegistry.class);
        remoteMcpService = mock(RemoteMcpService.class);
        AgentProperties properties = new AgentProperties();
        service = new AgentDefinitionServiceImpl(
                mapper,
                modelConfigService,
                skillCatalog,
                properties,
                agentRuntimeRegistry,
                remoteMcpService,
                mock(AgentMcpBinder.class),
                mock(AgentKnowledgeValidator.class));
    }

    @Test
    void createRejectsEmbeddingModel() {
        ModelConfig embedding = new ModelConfig();
        embedding.setId("emb-1");
        embedding.setModelType(ModelType.EMBEDDING);
        embedding.setEnabled(true);
        when(modelConfigService.findById("emb-1")).thenReturn(Optional.of(embedding));

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant",
                "Ops",
                null,
                true,
                AgentDefinitionConfig.of("", "emb-1", true, List.of()));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.create(spec, "admin"));
    }

    @Test
    void createRejectsUnknownSkill() {
        ModelConfig chat = chatModel("chat-1");
        when(modelConfigService.findById("chat-1")).thenReturn(Optional.of(chat));
        when(skillCatalog.mapEffective("default")).thenReturn(Map.of());

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant",
                "Ops",
                null,
                true,
                AgentDefinitionConfig.of("", "chat-1", false, List.of("no-such")));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.create(spec, "admin"));
    }

    @Test
    void createRejectsProbeReservedAgentId() {
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                AgentDefinitionConstants.PROBE_AGENT_ID,
                "Probe",
                null,
                true,
                AgentDefinitionConfig.of("", "", true, List.of()));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.create(spec, "admin"));
    }

    @Test
    void createPersistsDefaults() {
        when(mapper.insert(any(AgentDefinition.class))).thenReturn(1);

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant",
                "Ops",
                "desc",
                true,
                AgentDefinitionConfig.of("hi", "", true, List.of()));
        AgentDefinitionView view = service.create(spec, "admin");

        ArgumentCaptor<AgentDefinition> captor = ArgumentCaptor.forClass(AgentDefinition.class);
        verify(mapper).insert(captor.capture());
        AgentDefinition saved = captor.getValue();
        assertEquals("ops-assistant", saved.getId());
        assertTrue(saved.getEnabled());
        assertTrue(view.config().allSkills());
        assertEquals(List.of(), view.config().skills());
        assertTrue(view.config().followSystemDefaultModel());
        assertEquals("hi", view.config().systemPrompt());
    }

    @Test
    void requireEnabledRejectsDisabled() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(false);
        row.setConfigJson(AgentDefinitionConfig.defaults());
        when(mapper.selectById("ops-assistant")).thenReturn(row);

        assertThrows(VastCortexBadRequestException.class, () -> service.requireEnabled("ops-assistant"));
    }

    @Test
    void requireEnabledRejectsMissing() {
        when(mapper.selectById("missing")).thenReturn(null);
        assertThrows(VastCortexNotFoundException.class, () -> service.requireEnabled("missing"));
    }

    @Test
    void updateDisableSkipsBrokenModelReference() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(true);
        row.setConfigJson(AgentDefinitionConfig.of("a", "gone-model", true, List.of()));
        when(mapper.selectById("ops-assistant")).thenReturn(row);
        when(mapper.updateById(any(AgentDefinition.class))).thenReturn(1);
        when(modelConfigService.findById("gone-model")).thenReturn(Optional.empty());

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant", null, null, false, null);
        AgentDefinitionView view = service.update(spec, "admin");

        assertFalse(view.enabled());
        verify(mapper).updateById(any(AgentDefinition.class));
        verify(agentRuntimeRegistry).reload("ops-assistant");
    }

    @Test
    void updateReplacesConfigWhenProvided() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(true);
        row.setConfigJson(AgentDefinitionConfig.of("a", "chat-1", false, List.of("knowledge-qa")));
        when(mapper.selectById("ops-assistant")).thenReturn(row);
        when(mapper.updateById(any(AgentDefinition.class))).thenReturn(1);
        when(modelConfigService.findById("chat-1")).thenReturn(Optional.of(chatModel("chat-1")));
        when(skillCatalog.mapEffective("default")).thenReturn(Map.of(
                "knowledge-qa",
                new OverlaySkillCatalog.SkillView(
                        "knowledge-qa", "d", OverlaySkillCatalog.SOURCE_BUNDLED, true, Map.of())));

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant",
                null,
                null,
                null,
                AgentDefinitionConfig.of("b", "chat-1", false, List.of("knowledge-qa")));
        AgentDefinitionView view = service.update(spec, "admin");

        assertEquals("b", view.config().systemPrompt());
        assertNotNull(view.config().skills());
        assertEquals(List.of("knowledge-qa"), view.config().skills());
        verify(agentRuntimeRegistry).reload("ops-assistant");
    }

    @Test
    void deleteRemovesRowAndReloadsRuntime() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(true);
        when(mapper.selectById("ops-assistant")).thenReturn(row);
        when(mapper.deleteById("ops-assistant")).thenReturn(1);

        service.delete("ops-assistant");

        verify(mapper).deleteById("ops-assistant");
        verify(agentRuntimeRegistry).discard("ops-assistant");
    }

    @Test
    void deleteMissingThrowsNotFound() {
        when(mapper.selectById("missing")).thenReturn(null);
        assertThrows(VastCortexNotFoundException.class, () -> service.delete("missing"));
    }

    @Test
    void updateKeepsConfigWhenReplacementNull() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(true);
        row.setConfigJson(AgentDefinitionConfig.of("a", "chat-1", false, List.of("knowledge-qa")));
        when(mapper.selectById("ops-assistant")).thenReturn(row);
        when(mapper.updateById(any(AgentDefinition.class))).thenReturn(1);
        when(modelConfigService.findById("chat-1")).thenReturn(Optional.of(chatModel("chat-1")));
        when(skillCatalog.mapEffective("default")).thenReturn(Map.of(
                "knowledge-qa",
                new OverlaySkillCatalog.SkillView(
                        "knowledge-qa", "d", OverlaySkillCatalog.SOURCE_BUNDLED, true, Map.of())));

        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant", "Ops2", null, null, null);
        AgentDefinitionView view = service.update(spec, "admin");

        assertEquals("Ops2", view.name());
        assertEquals("a", view.config().systemPrompt());
        assertEquals(List.of("knowledge-qa"), view.config().skills());
        assertEquals(List.of(), view.config().mcps());
        assertEquals(BuiltinToolCatalog.readOnlyDefaults(), view.config().builtins());
        verify(agentRuntimeRegistry).reload("ops-assistant");
    }

    @Test
    void updateKeepsCustomBuiltinsAndShellWhenConfigOmitted() {
        AgentDefinition row = new AgentDefinition();
        row.setId("ops-assistant");
        row.setName("Ops");
        row.setEnabled(true);
        row.setConfigJson(AgentDefinitionConfig.of(
                "a", "chat-1", true, List.of(), List.of(), List.of("read_file", "write_file"), true));
        when(mapper.selectById("ops-assistant")).thenReturn(row);
        when(mapper.updateById(any(AgentDefinition.class))).thenReturn(1);
        when(modelConfigService.findById("chat-1")).thenReturn(Optional.of(chatModel("chat-1")));

        AgentDefinitionSpec spec = AgentDefinitionSpec.of("ops-assistant", "Ops2", null, null, null);
        AgentDefinitionView view = service.update(spec, "admin");

        assertEquals(List.of("read_file", "write_file"), view.config().builtins());
        assertTrue(view.config().shell());
    }

    @Test
    void rejectsDisabledMcpName() {
        doThrow(new VastCortexBadRequestException("mcp not enabled: gone"))
                .when(remoteMcpService).requireEnabledByName("gone");
        AgentDefinitionConfig config = AgentDefinitionConfig.of("p", "", true, List.of(), List.of("gone"));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> service.validateConfigReferences(config));
    }

    @Test
    void hasAnyDefinitionWhenEmpty() {
        when(mapper.selectCount(any())).thenReturn(0L);
        assertFalse(service.hasAnyDefinition());
    }

    @Test
    void hasAnyDefinitionWhenPresent() {
        when(mapper.selectCount(any())).thenReturn(2L);
        assertTrue(service.hasAnyDefinition());
    }

    private static ModelConfig chatModel(String id) {
        ModelConfig chat = new ModelConfig();
        chat.setId(id);
        chat.setModelType(ModelType.CHAT);
        chat.setEnabled(true);
        return chat;
    }
}
