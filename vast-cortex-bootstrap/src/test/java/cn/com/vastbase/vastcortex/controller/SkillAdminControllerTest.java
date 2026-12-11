package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.skill.admin.SkillAdminService;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.skill.install.SkillInstallService;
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
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SkillAdminController.class)
@EnableConfigurationProperties(AgentProperties.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class SkillAdminControllerTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;
    private static final String API_KEY = AuthTestFixtures.VALID_API_KEY;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SkillAdminService skillAdminService;

    @MockitoBean
    private SkillInstallService skillInstallService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stub() {
        AuthTestFixtures.stubJwt(jwtService);
        AuthTestFixtures.stubApiKey(apiKeyService);
        when(skillAdminService.list(null)).thenReturn(List.of());
        when(skillAdminService.list("default")).thenReturn(List.of(
                new OverlaySkillCatalog.SkillView(
                        "placeholder", "desc", OverlaySkillCatalog.SOURCE_BUNDLED, true,
                        SkillMetadata.normalize(Map.of()))));
    }

    @Test
    void skillsRequireAdminToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/skills"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void skillsRejectApiKey() throws Exception {
        mockMvc.perform(get("/api/v1/admin/skills")
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("admin_unauthorized"));
    }

    @Test
    void skillsListWithToken() throws Exception {
        mockMvc.perform(get("/api/v1/admin/skills")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void listBoundToolsWithToken() throws Exception {
        when(skillAdminService.listBoundTools()).thenReturn(List.of(
                new SkillAdminService.BoundToolView("search_manual", "manual corpus search")));
        mockMvc.perform(get("/api/v1/admin/skills/bound-tools")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("search_manual"));
    }

    @Test
    void getSkillDetailWithToken() throws Exception {
        when(skillAdminService.getDetail("knowledge-qa", "default")).thenReturn(
                new SkillAdminService.SkillDetail(
                        "knowledge-qa",
                        "desc",
                        OverlaySkillCatalog.SOURCE_BUNDLED,
                        true,
                        SkillMetadata.normalize(Map.of()),
                        "---\nname: knowledge-qa\n---\n\n# body\n",
                        Map.of("refs.md", "# refs")));
        mockMvc.perform(get("/api/v1/admin/skills/knowledge-qa")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("knowledge-qa"))
                .andExpect(jsonPath("$.source").value("bundled"))
                .andExpect(jsonPath("$.skillMarkdown").value(org.hamcrest.Matchers.containsString("knowledge-qa")))
                .andExpect(jsonPath("$.resources['refs.md']").value("# refs"));
    }

    @Test
    void deleteSkillWithToken() throws Exception {
        doNothing().when(skillAdminService).delete("custom");
        mockMvc.perform(delete("/api/v1/admin/skills/custom")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isNoContent());
        verify(skillAdminService).delete("custom");
    }

    @Test
    void enableSkill() throws Exception {
        when(skillAdminService.setEnabled("custom", "default", false)).thenReturn(
                new OverlaySkillCatalog.SkillView(
                        "custom", "d", OverlaySkillCatalog.SOURCE_RUNTIME, false,
                        SkillMetadata.normalize(Map.of())));
        mockMvc.perform(put("/api/v1/admin/skills/custom/enabled")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void composePrepareWithToken() throws Exception {
        when(skillInstallService.prepareCompose(anyString(), any(SkillInstallService.ComposeSpec.class)))
                .thenReturn(new SkillInstallService.PrepareResult(
                        "draft1", 1L, "ops-checklist", "desc", "compose",
                        Map.of(), List.of(), List.of(), true, false, 0));
        mockMvc.perform(post("/api/v1/admin/skills/compose/prepare")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"ops-checklist","description":"desc","body":"# body"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.draftId").value("draft1"))
                .andExpect(jsonPath("$.name").value("ops-checklist"));
    }

    @Test
    void importPrepareRejectsApiKey() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "SKILL.md", "text/markdown", "x".getBytes());
        mockMvc.perform(multipart("/api/v1/admin/skills/import/prepare")
                        .file(file)
                        .header("Authorization", "Bearer " + API_KEY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void confirmInstallWithToken() throws Exception {
        when(skillInstallService.confirm(
                        anyString(), eq("draft1"), anyBoolean(), anyString(), nullable(String.class)))
                .thenReturn(new OverlaySkillCatalog.SkillView(
                        "ops-checklist", "desc", OverlaySkillCatalog.SOURCE_RUNTIME, true,
                        SkillMetadata.normalize(Map.of())));
        mockMvc.perform(post("/api/v1/admin/skills/install-drafts/draft1/confirm")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"overwrite\":false,\"maxCapability\":\"write\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("ops-checklist"))
                .andExpect(jsonPath("$.source").value("runtime"));
    }

    @Test
    void discardDraftWithToken() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/skills/install-drafts/draft1")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk());
    }
}