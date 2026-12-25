package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.definition.service.impl.AgentDefinitionServiceImpl;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class AgentDefinitionSandboxWriteTest {

    private AgentProperties properties;
    private AgentDefinitionServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        service = new AgentDefinitionServiceImpl(
                mock(AgentDefinitionMapper.class),
                mock(ModelConfigService.class),
                mock(OverlaySkillCatalog.class),
                properties,
                mock(AgentRuntimeRegistry.class),
                mock(RemoteMcpService.class),
                mock(AgentMcpBinder.class),
                mock(AgentKnowledgeValidator.class));
    }

    @Test
    void createDockerRejectedWhenSiteDisabled() {
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant",
                "Ops",
                null,
                true,
                dockerConfig());
        assertThrows(VastCortexBadRequestException.class, () -> service.create(spec, "admin"));
    }

    @Test
    void createShellLocalRejectedWhenRequired() {
        properties.getSandbox().setRequireSandboxForShell(true);
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "", "", true, List.of(), List.of(), List.of("read_file"), true);
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                "ops-assistant", "Ops", null, true, config);
        assertThrows(VastCortexBadRequestException.class, () -> service.create(spec, "admin"));
    }

    private static AgentDefinitionConfig dockerConfig() {
        return AgentDefinitionConfig.of(
                "",
                "",
                true,
                List.of(),
                List.of(),
                List.of("read_file"),
                true,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "vastcortex-agent-sandbox:3.13", "USER"));
    }
}
