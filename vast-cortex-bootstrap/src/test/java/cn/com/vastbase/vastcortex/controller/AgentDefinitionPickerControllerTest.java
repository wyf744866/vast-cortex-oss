package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentSandboxConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AgentDefinitionPickerController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class AgentDefinitionPickerControllerTest {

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
    void pickerSummaryIncludesSandboxMode() throws Exception {
        AgentDefinitionConfig docker = AgentDefinitionConfig.of(
                "",
                "",
                true,
                List.of(),
                List.of(),
                List.of("read_file"),
                false,
                null,
                null,
                AgentSandboxConfig.of("DOCKER", "", "USER"));
        when(definitionService.listEnabled()).thenReturn(List.of(
                new AgentDefinitionView("ops", "Ops", "", true, docker, "a", "a", 0L, 0L),
                new AgentDefinitionView(
                        "legacy",
                        "Legacy",
                        "",
                        true,
                        AgentDefinitionConfig.defaults(),
                        "a",
                        "a",
                        0L,
                        0L)));

        mockMvc.perform(get("/api/v1/agent/definitions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sandboxMode").value("DOCKER"))
                .andExpect(jsonPath("$[0].config").doesNotExist())
                .andExpect(jsonPath("$[1].sandboxMode").value("LOCAL"));
    }

    @Test
    void pickerWithoutJwtIs401() throws Exception {
        mockMvc.perform(get("/api/v1/agent/definitions"))
                .andExpect(status().isUnauthorized());
    }
}
