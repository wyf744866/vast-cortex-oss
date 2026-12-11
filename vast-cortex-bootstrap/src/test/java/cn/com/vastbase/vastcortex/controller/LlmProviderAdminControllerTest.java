package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.service.LlmProviderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = LlmProviderAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class LlmProviderAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String BASE = "/api/v1/admin/providers";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LlmProviderService providerService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void listMasksApiKey() throws Exception {
        LlmProvider row = provider("p1", "OpenAI", "https://api.openai.com/v1", "sk-live");
        when(providerService.list()).thenReturn(List.of(row));

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("p1"))
                .andExpect(jsonPath("$[0].apiKey").value("****"));
    }

    @Test
    void createMasksApiKeyAndDoesNotEchoPlaintext() throws Exception {
        when(providerService.create(any(LlmProvider.class))).thenAnswer(inv -> {
            LlmProvider saved = inv.getArgument(0);
            saved.setId("p1");
            return saved;
        });

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "OpenAI",
                                  "baseUrl": "https://api.openai.com/v1",
                                  "apiKey": "sk-live"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apiKey").value("****"))
                .andExpect(jsonPath("$.baseUrl").value("https://api.openai.com/v1"));
    }

    @Test
    void updateDropsMaskedApiKeySoRepositoryKeepsOld() throws Exception {
        when(providerService.update(any(LlmProvider.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put(BASE + "/p1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Renamed",
                                  "baseUrl": "https://new.example/v1",
                                  "apiKey": "****"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.baseUrl").value("https://new.example/v1"));

        ArgumentCaptor<LlmProvider> captor = ArgumentCaptor.forClass(LlmProvider.class);
        verify(providerService).update(captor.capture());
        assertEquals("Renamed", captor.getValue().getName());
        assertEquals("https://new.example/v1", captor.getValue().getBaseUrl());
        assertNull(captor.getValue().getApiKey());
    }

    @Test
    void updatePassesNewApiKey() throws Exception {
        when(providerService.update(any(LlmProvider.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put(BASE + "/p1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "OpenAI",
                                  "baseUrl": "https://api.openai.com/v1",
                                  "apiKey": "sk-new"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiKey").value("****"));

        ArgumentCaptor<LlmProvider> captor = ArgumentCaptor.forClass(LlmProvider.class);
        verify(providerService).update(captor.capture());
        assertEquals("sk-new", captor.getValue().getApiKey());
    }

    private static LlmProvider provider(String id, String name, String baseUrl, String apiKey) {
        LlmProvider row = new LlmProvider();
        row.setId(id);
        row.setName(name);
        row.setBaseUrl(baseUrl);
        row.setApiKey(apiKey);
        return row;
    }
}
