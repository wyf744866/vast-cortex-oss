package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.AuthTestFixtures;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.controller.GlobalExceptionHandler;
import cn.com.vastbase.vastcortex.controller.MemoryAdminController;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MemoryAdminController.class)
@TestPropertySource(properties = "vast-cortex.agent.http-enabled=true")
@Import({
        ConsoleWebConfig.class,
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class ConsoleWebConfigTest {

    private static final String TOKEN = AuthTestFixtures.VALID_JWT;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void stubAuth() {
        AuthTestFixtures.stubJwt(jwtService);
    }

    @Test
    void spaDeepLinkReturnsIndexHtml() throws Exception {
        mockMvc.perform(get("/console/models"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("console-test")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")));
    }

    @Test
    void consoleRootServesIndex() throws Exception {
        mockMvc.perform(get("/console/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("console-test")));
    }

    @Test
    void assetsUseLongCache() throws Exception {
        mockMvc.perform(get("/console/assets/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("hashed-asset")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")));
    }

    @Test
    void adminApiStillReturnsJsonNotHtml() throws Exception {
        mockMvc.perform(get("/api/v1/admin/memory")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }
}
