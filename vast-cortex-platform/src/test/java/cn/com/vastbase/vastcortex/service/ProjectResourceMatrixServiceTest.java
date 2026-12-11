package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.OverrideCell;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import cn.com.vastbase.vastcortex.service.impl.ProjectResourceMatrixServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectResourceMatrixServiceTest {

    @Mock
    private ApiKeyService apiKeyService;
    @Mock
    private ProjectModelOverrideService projectModelOverrideService;
    @Mock
    private RemoteKnowledgeService remoteKnowledgeService;
    @Mock
    private RemoteMcpService remoteMcpService;
    @Mock
    private EvaluationService evaluationService;

    @InjectMocks
    private ProjectResourceMatrixServiceImpl service;

    @Test
    void noKeysYieldsEmptyMatrix() {
        when(apiKeyService.list()).thenReturn(List.of());

        assertThat(service.rows()).isEmpty();
    }

    @Test
    void rowsMatchKeysWithOverridesAndAnnotations() {
        when(apiKeyService.list()).thenReturn(List.of(
                key("k2", "dts-prod"),
                key("k1", "ai-ops")));
        when(projectModelOverrideService.listAll()).thenReturn(List.of(
                new ProjectModelOverrides(
                        "ai-ops",
                        new OverrideCell("fast", "fast", true),
                        null, null, null, null)));
        when(remoteKnowledgeService.listProjectAnnotations())
                .thenReturn(Map.of("kb-scoped", List.of("ai-ops")));
        RemoteKnowledgeConnection scoped = new RemoteKnowledgeConnection();
        scoped.setId("kb-scoped");
        scoped.setName("rag-scoped");
        scoped.setEnabled(true);
        RemoteKnowledgeConnection open = new RemoteKnowledgeConnection();
        open.setId("kb-open");
        open.setName("rag-open");
        open.setEnabled(true);
        RemoteKnowledgeConnection disabledKb = new RemoteKnowledgeConnection();
        disabledKb.setId("kb-off");
        disabledKb.setName("rag-off");
        disabledKb.setEnabled(false);
        when(remoteKnowledgeService.listQuiet()).thenReturn(List.of(scoped, open, disabledKb));
        when(remoteMcpService.listProjectAnnotations()).thenReturn(Map.of());
        RemoteMcpEndpoint mcpOpen = new RemoteMcpEndpoint();
        mcpOpen.setId("m-open");
        mcpOpen.setName("tools-open");
        mcpOpen.setStatus("enabled");
        RemoteMcpEndpoint mcpOff = new RemoteMcpEndpoint();
        mcpOff.setId("m-off");
        mcpOff.setName("tools-off");
        mcpOff.setStatus("disabled");
        when(remoteMcpService.listQuiet()).thenReturn(List.of(mcpOpen, mcpOff));
        EvaluationConnection evaluation = new EvaluationConnection();
        evaluation.setId("eval-1");
        evaluation.setName("langfuse-A");
        evaluation.setEnabled(true);
        evaluation.setProjects(List.of("dts-prod"));
        EvaluationConnection evaluationOff = new EvaluationConnection();
        evaluationOff.setId("eval-off");
        evaluationOff.setName("langfuse-off");
        evaluationOff.setEnabled(false);
        evaluationOff.setProjects(List.of("dts-prod", "ai-ops"));
        when(evaluationService.listQuiet()).thenReturn(List.of(evaluation, evaluationOff));

        List<ProjectMatrixResponse> rows = service.rows();

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getProject()).isEqualTo("ai-ops");
        assertThat(rows.get(1).getProject()).isEqualTo("dts-prod");
        assertThat(rows.get(0).getModels().getDefaultModel().getValue()).isEqualTo("fast");
        // 未标注资源对全项目可见；显式标注仅落在目标项目；停用项不进矩阵
        assertThat(rows.get(0).getKnowledge()).extracting(ProjectMatrixResponse.ResourceItemView::getName)
                .containsExactlyInAnyOrder("rag-scoped", "rag-open");
        assertThat(rows.get(1).getKnowledge()).extracting(ProjectMatrixResponse.ResourceItemView::getName)
                .containsExactly("rag-open");
        assertThat(rows.get(0).getMcp()).extracting(ProjectMatrixResponse.ResourceItemView::getName)
                .containsExactly("tools-open");
        assertThat(rows.get(1).getMcp()).extracting(ProjectMatrixResponse.ResourceItemView::getName)
                .containsExactly("tools-open");
        assertThat(rows.get(0).getEvaluation()).isEmpty();
        assertThat(rows.get(1).getEvaluation()).hasSize(1);

        Optional<ProjectMatrixResponse> rowOf = service.rowOf("dts-prod");
        assertThat(rowOf).isPresent();
        assertThat(rowOf.get().getApiKeyId()).isEqualTo("k2");
    }

    private static ApiKeyRecord key(String id, String name) {
        return new ApiKeyRecord(id, name, "vk-" + id, Instant.EPOCH);
    }
}
