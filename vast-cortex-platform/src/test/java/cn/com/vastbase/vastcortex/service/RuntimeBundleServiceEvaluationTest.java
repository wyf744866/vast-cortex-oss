package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuntimeBundleServiceEvaluationTest {

    @Mock
    private RemoteKnowledgeService remoteKnowledgeService;
    @Mock
    private RemoteMcpService remoteMcpService;
    @Mock
    private EvaluationService evaluationService;
    @Mock
    private SystemModelService systemModelService;
    @Mock
    private ConfigRevisionService configRevisionService;
    @InjectMocks
    private RuntimeBundleService runtimeBundleService;

    @org.junit.jupiter.api.BeforeEach
    void stubInference() {
        when(systemModelService.assignedForProject(any(), any())).thenReturn(java.util.Optional.empty());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
    }

    @Test
    void loadReturnsBoundEnabledEvaluationForProject() {
        when(configRevisionService.current()).thenReturn(3L);
        when(systemModelService.aliases()).thenReturn(List.of("default"));
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());

        EvaluationConnection row = enabledBound("eval-1", "xiaohailing");
        when(evaluationService.listEnabledForProject("xiaohailing")).thenReturn(List.of(row));

        RuntimeBundleResponse body = runtimeBundleService.load("xiaohailing", "http://localhost/v1");

        assertThat(body.getEvaluation()).hasSize(1);
        assertThat(body.getEvaluation().get(0).getId()).isEqualTo("eval-1");
        assertThat(body.getEvaluation().get(0).getSecretKey()).isEqualTo("sk-plain");
    }

    @Test
    void loadExcludesWhenProjectUnbound() {
        when(configRevisionService.current()).thenReturn(1L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(evaluationService.listEnabledForProject("other")).thenReturn(List.of());

        RuntimeBundleResponse body = runtimeBundleService.load("other", "http://localhost/v1");

        assertThat(body.getEvaluation()).isEmpty();
    }

    @Test
    void loadReturnsEmptyWhenMultipleEnabledMatch() {
        when(configRevisionService.current()).thenReturn(1L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(evaluationService.listEnabledForProject("xiaohailing")).thenReturn(List.of(
                enabledBound("a", "xiaohailing"),
                enabledBound("b", "xiaohailing")));

        RuntimeBundleResponse body = runtimeBundleService.load("xiaohailing", "http://localhost/v1");

        assertThat(body.getEvaluation()).isEmpty();
    }

    private static EvaluationConnection enabledBound(String id, String project) {
        EvaluationConnection row = new EvaluationConnection();
        row.setId(id);
        row.setName(id);
        row.setType(EvaluationConnection.TYPE_LANGFUSE);
        row.setBaseUrl("https://langfuse.example");
        row.setPublicKey("pk");
        row.setSecretKey("sk-plain");
        row.setEnabled(true);
        row.setProjects(List.of(project));
        return row;
    }
}
