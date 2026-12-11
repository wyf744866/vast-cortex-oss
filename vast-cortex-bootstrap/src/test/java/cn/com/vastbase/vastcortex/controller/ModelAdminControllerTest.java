package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import cn.com.vastbase.vastcortex.llm.service.ModelAdminService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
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
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ModelAdminController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class ModelAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String API_KEY = AuthTestFixtures.VALID_API_KEY;
    private static final String BASE = "/api/v1/admin/models";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ModelAdminService service;

    @MockitoBean
    private SystemModelService systemModelService;

    @MockitoBean
    private ModelConnectionResolver connectionResolver;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
        when(systemModelService.assigned(any())).thenReturn(Optional.empty());
        when(connectionResolver.attach(any(ModelConfig.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void missingTokenRejected() throws Exception {
        mockMvc.perform(get(BASE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void wrongTokenRejected() throws Exception {
        mockMvc.perform(get(BASE).header("Authorization", "Bearer nope"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void invalidApiKeyRejected() throws Exception {
        mockMvc.perform(get(BASE).header("Authorization", "Bearer vc_invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("api_key_unauthorized"));
    }

    @Test
    void listMarksSystemPrimaryAliasAsActive() throws Exception {
        ModelConfig activeChat = new ModelConfig("m1", "chat-model", ModelType.CHAT, "https://example.test",
                "sk-secret", "model", 0.0, null);
        ModelConfig otherChat = new ModelConfig("m2", "other", ModelType.CHAT, "https://example.test",
                "sk-secret", "model-2", 0.0, null);
        when(service.list(ModelType.CHAT)).thenReturn(List.of(activeChat, otherChat));
        when(service.list(ModelType.EMBEDDING)).thenReturn(List.of());
        when(service.list(ModelType.RERANK)).thenReturn(List.of());
        when(service.list(ModelType.OCR)).thenReturn(List.of());
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(activeChat));

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("m1"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].id").value("m2"))
                .andExpect(jsonPath("$[1].active").value(false));
    }

    @Test
    void getFillsBaseUrlFromProviderConnection() throws Exception {
        ModelConfig catalog = new ModelConfig("m1", "n", ModelType.CHAT, null,
                null, "m", 0.0, null);
        catalog.setProviderId("p1");
        ModelConfig attached = catalog.copy();
        attached.setBaseUrl("https://upstream.example/v1");
        attached.setApiKey("sk-live");
        when(service.get("m1")).thenReturn(catalog);
        when(connectionResolver.attach(catalog)).thenReturn(attached);

        mockMvc.perform(get(BASE + "/m1").header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseUrl").value("https://upstream.example/v1"))
                .andExpect(jsonPath("$.apiKey").value(""));
    }

    @Test
    void getMarksActiveWhenAssignedToPrimaryAlias() throws Exception {
        ModelConfig cfg = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(cfg);
        when(systemModelService.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(cfg));

        mockMvc.perform(get(BASE + "/m1").header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void listWithApiKeyMasksApiKey() throws Exception {
        ModelConfig cfg = new ModelConfig("m1", "chat-model", ModelType.CHAT, "https://example.test",
                "sk-secret", "model", 0.0, null);
        when(service.list(ModelType.CHAT)).thenReturn(List.of(cfg));
        when(service.list(ModelType.EMBEDDING)).thenReturn(List.of());

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("m1"))
                .andExpect(jsonPath("$[0].apiKey").value("********"));
    }

    @Test
    void getByIdWithApiKey() throws Exception {
        ModelConfig cfg = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(cfg);

        mockMvc.perform(get(BASE + "/m1").header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("m1"));
    }

    @Test
    void testWithApiKey() throws Exception {
        ModelConfig cfg = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(cfg);
        when(service.test("m1", ModelType.CHAT)).thenReturn(
                cn.com.vastbase.vastcortex.llm.model.ModelProbeResult.success(
                        java.time.Instant.parse("2024-06-01T00:00:00Z")));

        mockMvc.perform(post(BASE + "/m1/test").header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.probeStatus").value("OK"));
    }

    @Test
    void listWithTokenMasksApiKey() throws Exception {
        ModelConfig cfg = new ModelConfig("m1", "chat-model", ModelType.CHAT, "https://example.test",
                "sk-secret", "model", 0.0, null);
        when(service.list(ModelType.CHAT)).thenReturn(List.of(cfg));
        when(service.list(ModelType.EMBEDDING)).thenReturn(List.of());

        mockMvc.perform(get(BASE).header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("m1"))
                .andExpect(jsonPath("$[0].apiKey").value("********"))
                .andExpect(jsonPath("$[0].modelType").value("chat"));
    }

    @Test
    void listByTypeOnlyQueriesThatType() throws Exception {
        when(service.list(ModelType.EMBEDDING)).thenReturn(List.of());

        mockMvc.perform(get(BASE).param("type", "embedding")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk());

        verify(service).list(ModelType.EMBEDDING);
        verify(service, never()).list(ModelType.CHAT);
    }

    @Test
    void createChatUsesBodyModelType() throws Exception {
        ModelConfig created = new ModelConfig("c1", "chat", ModelType.CHAT, "https://x",
                "sk", "m", 0.2, null);
        when(service.create(any(ModelConfig.class))).thenReturn(created);

        mockMvc.perform(post(BASE)
                        .param("type", "embedding")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "id": "c1",
                                  "name": "chat",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "baseUrl": "https://x",
                                  "apiKey": "sk",
                                  "model": "m",
                                  "temperature": 0.2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelType").value("chat"));

        verify(service).create(any(ModelConfig.class));
    }

    @Test
    void createAllowsMissingApiKey() throws Exception {
        ModelConfig created = new ModelConfig("local", "local", ModelType.CHAT, "http://127.0.0.1:11434",
                "", "llama3", 0.0, null);
        when(service.create(any(ModelConfig.class))).thenReturn(created);

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "本地模型",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "baseUrl": "http://127.0.0.1:11434",
                                  "model": "llama3"
                                }
                                """))
                .andExpect(status().isOk());

        verify(service).create(any(ModelConfig.class));
    }

    @Test
    void createPassesPlainPathStyleToService() throws Exception {
        ModelConfig created = new ModelConfig("c2", "self-hosted", ModelType.CHAT, "http://10.0.0.8:8080",
                "", "m", 0.0, null);
        created.setPathStyle(PathStyle.PLAIN);
        when(service.create(any(ModelConfig.class))).thenReturn(created);

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "self-hosted",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "baseUrl": "http://10.0.0.8:8080",
                                  "pathStyle": "plain",
                                  "model": "m"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pathStyle").value("plain"));

        ArgumentCaptor<ModelConfig> captor = ArgumentCaptor.forClass(ModelConfig.class);
        verify(service).create(captor.capture());
        assertEquals(PathStyle.PLAIN, captor.getValue().getPathStyle());
    }

    @Test
    void createDefaultsPathStyleToAuto() throws Exception {
        ModelConfig created = new ModelConfig("c3", "cloud", ModelType.CHAT, "https://api.deepseek.com",
                "sk", "m", 0.0, null);
        when(service.create(any(ModelConfig.class))).thenReturn(created);

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "cloud",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "baseUrl": "https://api.deepseek.com",
                                  "model": "m"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pathStyle").value("auto"));

        ArgumentCaptor<ModelConfig> captor = ArgumentCaptor.forClass(ModelConfig.class);
        verify(service).create(captor.capture());
        assertEquals(PathStyle.AUTO, captor.getValue().getPathStyle());
    }

    @Test
    void createRejectsUnknownPathStyle() throws Exception {
        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "typo",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "baseUrl": "http://10.0.0.8:8080",
                                  "pathStyle": "plian",
                                  "model": "m"
                                }
                                """))
                .andExpect(status().isBadRequest());

        verify(service, never()).create(any());
    }

    @Test
    void updateAppliesPathStyle() throws Exception {
        ModelConfig existing = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(existing);
        when(service.update(any(ModelConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put(BASE + "/m1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pathStyle": "plain"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pathStyle").value("plain"));

        assertEquals(PathStyle.PLAIN, existing.getPathStyle());
    }

    @Test
    void getWithMismatchedTypeReturnsNotFound() throws Exception {
        when(service.get(eq("m1"), eq(ModelType.EMBEDDING)))
                .thenThrow(new VastCortexNotFoundException("model not found as embedding: m1"));

        mockMvc.perform(get(BASE + "/m1").param("type", "embedding")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateRejectsModelTypeChange() throws Exception {
        ModelConfig existing = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(existing);

        mockMvc.perform(put(BASE + "/m1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "modelType": "embedding",
                                  "name": "renamed"
                                }
                                """))
                .andExpect(status().isBadRequest());

        verify(service, never()).update(any());
    }

    @Test
    void updateRejectsDimensionsChangeOnSystemEmbedding() throws Exception {
        ModelConfig existing = new ModelConfig("e1", "n", ModelType.EMBEDDING, "https://x",
                "sk", "m", null, 1536);
        when(service.get("e1")).thenReturn(existing);
        when(systemModelService.assigned(SystemModelAliases.EMBEDDING)).thenReturn(Optional.of(existing));

        mockMvc.perform(put(BASE + "/e1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "dimensions": 1024
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        containsString("cannot change dimensions of the system embedding model")));

        verify(service, never()).update(any());
    }

    @Test
    void updateAllowsDimensionsChangeWhenNotSystemEmbedding() throws Exception {
        ModelConfig existing = new ModelConfig("e1", "n", ModelType.EMBEDDING, "https://x",
                "sk", "m", null, 1536);
        when(service.get("e1")).thenReturn(existing);
        when(systemModelService.assigned(SystemModelAliases.EMBEDDING)).thenReturn(Optional.empty());
        when(service.update(any(ModelConfig.class))).thenReturn(existing);

        mockMvc.perform(put(BASE + "/e1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "renamed",
                                  "dimensions": 1024
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dimensions").value(1024));

        verify(service).update(any(ModelConfig.class));
    }

    @Test
    void updateAcceptsSameDimensionsOnActiveEmbedding() throws Exception {
        ModelConfig existing = new ModelConfig("e1", "n", ModelType.EMBEDDING, "https://x",
                "sk", "m", null, 1536);
        when(service.get("e1")).thenReturn(existing);
        when(service.update(any(ModelConfig.class))).thenReturn(existing);

        mockMvc.perform(put(BASE + "/e1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "renamed",
                                  "dimensions": 1536
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dimensions").value(1536));

        verify(service).update(any(ModelConfig.class));
    }

    @Test
    void updateAcceptsOmittedDimensions() throws Exception {
        ModelConfig existing = new ModelConfig("e1", "n", ModelType.EMBEDDING, "https://x",
                "sk", "m", null, null);
        when(service.get("e1")).thenReturn(existing);
        when(service.update(any(ModelConfig.class))).thenReturn(existing);

        mockMvc.perform(put(BASE + "/e1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "renamed"
                                }
                                """))
                .andExpect(status().isOk());

        verify(service).update(any(ModelConfig.class));
    }

    @Test
    void getMasksOwnModelApiKeyWithoutEchoingPlaintext() throws Exception {
        ModelConfig catalog = new ModelConfig("m1", "n", ModelType.CHAT, null,
                "sk-model-secret", "m", 0.0, null);
        catalog.setProviderId("p1");
        ModelConfig attached = catalog.copy();
        attached.setBaseUrl("https://upstream.example/v1");
        when(service.get("m1")).thenReturn(catalog);
        when(connectionResolver.attach(catalog)).thenReturn(attached);

        mockMvc.perform(get(BASE + "/m1").header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseUrl").value("https://upstream.example/v1"))
                .andExpect(jsonPath("$.apiKey").value("********"));
    }

    @Test
    void createDropsMaskedApiKey() throws Exception {
        ModelConfig created = new ModelConfig("c1", "chat", ModelType.CHAT, null,
                null, "m", 0.0, null);
        when(service.create(any(ModelConfig.class))).thenReturn(created);

        mockMvc.perform(post(BASE)
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "chat",
                                  "modelType": "chat",
                                  "providerId": "p1",
                                  "apiKey": "********",
                                  "model": "m"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiKey").value(""));

        ArgumentCaptor<ModelConfig> captor = ArgumentCaptor.forClass(ModelConfig.class);
        verify(service).create(captor.capture());
        assertNull(captor.getValue().getApiKey());
    }

    @Test
    void updateIgnoresMaskedApiKey() throws Exception {
        ModelConfig existing = new ModelConfig("m1", "n", ModelType.CHAT, null,
                "sk-real", "m", 0.0, null);
        when(service.get("m1")).thenReturn(existing);
        when(service.update(any(ModelConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put(BASE + "/m1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "apiKey": "********"
                                }
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<ModelConfig> captor = ArgumentCaptor.forClass(ModelConfig.class);
        verify(service).update(captor.capture());
        assertEquals("sk-real", captor.getValue().getApiKey());
    }

    @Test
    void updateClearApiKeyOverrideRemovesModelKey() throws Exception {
        ModelConfig existing = new ModelConfig("m1", "n", ModelType.CHAT, null,
                "sk-real", "m", 0.0, null);
        when(service.get("m1")).thenReturn(existing);
        when(service.update(any(ModelConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put(BASE + "/m1")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "clearApiKeyOverride": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiKey").value(""));

        ArgumentCaptor<ModelConfig> captor = ArgumentCaptor.forClass(ModelConfig.class);
        verify(service).update(captor.capture());
        assertNull(captor.getValue().getApiKey());
    }

    @Test
    void deleteSucceeds() throws Exception {
        ModelConfig existing = new ModelConfig("m1", "n", ModelType.CHAT, "https://x",
                "sk", "m", 0.0, null);
        when(service.get("m1")).thenReturn(existing);

        mockMvc.perform(delete(BASE + "/m1")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isNoContent());

        verify(service).delete("m1", ModelType.CHAT);
    }
}
