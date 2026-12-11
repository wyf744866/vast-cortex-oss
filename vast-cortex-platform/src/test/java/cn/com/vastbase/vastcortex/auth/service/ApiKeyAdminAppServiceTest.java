package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiKeyAdminAppServiceTest {

    @Mock
    private ApiKeyService apiKeyService;
    @Mock
    private EvaluationService evaluationService;

    @InjectMocks
    private ApiKeyAdminAppService apiKeyAdminAppService;

    @Test
    void deleteWhenUnboundDelegates() {
        when(apiKeyService.get("id1")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd", "vc_abcdsecret"));
        when(evaluationService.hasProjectBinding("demo-app")).thenReturn(false);

        apiKeyAdminAppService.delete("id1");

        verify(apiKeyService).delete(eq("id1"));
    }

    @Test
    void requireDeletableWhenBoundRejected() {
        when(apiKeyService.get("id1")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd", "vc_abcdsecret"));
        when(evaluationService.hasProjectBinding("demo-app")).thenReturn(true);

        assertThatThrownBy(() -> apiKeyAdminAppService.requireDeletable("id1"))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("bound to evaluation");
        verify(apiKeyService, never()).delete(eq("id1"));
    }

    @Test
    void deleteWhenBoundRejected() {
        when(apiKeyService.get("id1")).thenReturn(
                new ApiKeyService.CreatedApiKey("id1", "demo-app", "vc_abcd", "vc_abcdsecret"));
        when(evaluationService.hasProjectBinding("demo-app")).thenReturn(true);

        assertThatThrownBy(() -> apiKeyAdminAppService.delete("id1"))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("bound to evaluation");
        verify(apiKeyService, never()).delete(eq("id1"));
    }
}
