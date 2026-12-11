package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.interceptor.AdminJwtInterceptor;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyInterceptor;
import cn.com.vastbase.vastcortex.interceptor.AuthWebConfig;
import cn.com.vastbase.vastcortex.interceptor.DualAuthInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = HealthController.class)
@Import({
        AuthWebConfig.class,
        AdminJwtInterceptor.class,
        DualAuthInterceptor.class,
        ApiKeyInterceptor.class,
        GlobalExceptionHandler.class
})
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DataSource dataSource;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @Test
    void healthOkWithoutAuthorization() throws Exception {
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(anyInt())).thenReturn(true);

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("ok"));
    }

    @Test
    void healthDownWhenDatabaseInvalid() throws Exception {
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(anyInt())).thenReturn(false);

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("database unavailable"));
    }

    @Test
    void healthDownWhenConnectionThrows() throws Exception {
        when(dataSource.getConnection()).thenThrow(new RuntimeException("connection refused"));

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("database unavailable"));
    }
}
