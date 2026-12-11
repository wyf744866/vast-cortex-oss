package cn.com.vastbase.vastcortex.evaluation.service.impl;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationConnectionRecord;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationConnectionMapper;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationProjectMapper;
import cn.com.vastbase.vastcortex.evaluation.probe.EvaluationProbeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvaluationServiceImplTest {

    @Mock
    private EvaluationConnectionMapper mapper;
    @Mock
    private EvaluationProjectMapper projectMapper;
    @Mock
    private LlmCryptoService crypto;
    @Mock
    private ApiKeyService apiKeyService;
    @Mock
    private ConfigRevisionService configRevisionService;
    @Mock
    private EvaluationProbeService probeService;

    @InjectMocks
    private EvaluationServiceImpl evaluationService;

    @Test
    void createRejectsUnknownProject() {
        when(apiKeyService.existsByName("missing")).thenReturn(false);

        EvaluationConnection connection = baseConnection();
        connection.setProjects(List.of("missing"));

        assertThatThrownBy(() -> evaluationService.create(connection))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("unknown api key project");
        verify(mapper, never()).insert(any(EvaluationConnectionRecord.class));
    }

    @Test
    void createRejectsDuplicateEnabledBinding() {
        when(apiKeyService.existsByName("xiaohailing")).thenReturn(true);
        when(projectMapper.findOtherEnabledIdBoundToProject(eq("xiaohailing"), eq(null)))
                .thenReturn(Optional.of("other-id"));

        EvaluationConnection connection = baseConnection();
        connection.setProjects(List.of("xiaohailing"));

        assertThatThrownBy(() -> evaluationService.create(connection))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("already bound");
        verify(mapper, never()).insert(any(EvaluationConnectionRecord.class));
    }

    private static EvaluationConnection baseConnection() {
        EvaluationConnection connection = new EvaluationConnection();
        connection.setName("lf");
        connection.setBaseUrl("https://langfuse.example");
        connection.setSecretKey("sk");
        connection.setEnabled(true);
        return connection;
    }
}
