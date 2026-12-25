package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AgentDefinitionAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class AgentDefinitionAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AgentDefinitionService definitionService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
    }

    @Test
    void missingJwtIs401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/agents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void omittedSandboxReadsBackLocalDefaults() throws Exception {
        AgentDefinitionConfig config = AgentDefinitionConfig.defaults();
        when(definitionService.findById("ops")).thenReturn(Optional.of(view(config)));

        mockMvc.perform(get("/api/v1/admin/agents/ops")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.config.sandbox.mode").value("LOCAL"))
                .andExpect(jsonPath("$.config.sandbox.image").value(""))
                .andExpect(jsonPath("$.config.sandbox.isolationScope").value("USER"));
    }

    @Test
    void dockerWriteWhenDisabledIs400() throws Exception {
        when(definitionService.create(any(AgentDefinitionSpec.class), eq("admin")))
                .thenThrow(new VastCortexBadRequestException(
                        "sandbox.mode=DOCKER requires vast-cortex.agent.sandbox.enabled=true"));

        mockMvc.perform(post("/api/v1/admin/agents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"agentId":"ops","name":"Ops","config":{"sandbox":{"mode":"DOCKER"}}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void unknownSandboxFieldIs400() throws Exception {
        mockMvc.perform(post("/api/v1/admin/agents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"agentId":"ops","name":"Ops","config":{"sandbox":{"privileged":true}}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void explicitDockerSandboxIsReturned() throws Exception {
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "",
                "",
                true,
                List.of(),
                List.of(),
                List.of("read_file"),
                true,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "vastcortex-agent-sandbox:3.13", "SESSION"));
        when(definitionService.create(any(AgentDefinitionSpec.class), eq("admin")))
                .thenReturn(view(config));

        mockMvc.perform(post("/api/v1/admin/agents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"agentId":"ops","name":"Ops","config":{"sandbox":{"mode":"DOCKER","image":"vastcortex-agent-sandbox:3.13","isolationScope":"SESSION"}}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.config.sandbox.mode").value("DOCKER"))
                .andExpect(jsonPath("$.sandboxMode").value("DOCKER"));
    }

    private static AgentDefinitionView view(AgentDefinitionConfig config) {
        return new AgentDefinitionView(
                "ops", "Ops", "", true, config, "admin", "admin", 0L, 0L);
    }
}
