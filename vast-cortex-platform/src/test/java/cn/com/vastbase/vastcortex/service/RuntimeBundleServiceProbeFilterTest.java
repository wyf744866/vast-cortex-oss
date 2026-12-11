package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuntimeBundleServiceProbeFilterTest {

    private static final String PROJECT = "xiaohailing";
    private static final String GATEWAY = "http://localhost/v1";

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

    @BeforeEach
    void stubCommon() {
        when(configRevisionService.current()).thenReturn(1L);
        when(systemModelService.aliases()).thenReturn(List.of());
        when(systemModelService.assignedForProject(any(), any())).thenReturn(Optional.empty());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(java.util.Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(java.util.Map.of());
    }

    @Test
    void excludesNonDeliverableKnowledge() {
        RemoteKnowledgeConnection ok = knowledge("k-ok", ProbeStatus.OK);
        RemoteKnowledgeConnection bad = knowledge("k-bad", ProbeStatus.UNREACHABLE);
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of(ok, bad));
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        when(evaluationService.listEnabledForProject(PROJECT)).thenReturn(List.of());

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getKnowledge()).hasSize(1);
        assertThat(body.getKnowledge().get(0).getId()).isEqualTo("k-ok");
    }

    @Test
    void evaluationProbeFailureYieldsEmptyArray() {
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of());
        EvaluationConnection bad = evaluation("e1", ProbeStatus.AUTH_FAILED);
        when(evaluationService.listEnabledForProject(PROJECT)).thenReturn(List.of(bad));

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getEvaluation()).isEmpty();
    }

    @Test
    void mcpUnverifiedStillIncluded() {
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(evaluationService.listEnabledForProject(PROJECT)).thenReturn(List.of());
        RemoteMcpEndpoint mcp = new RemoteMcpEndpoint();
        mcp.setId("m1");
        mcp.setName("tools");
        mcp.setEndpoint("https://mcp.example");
        mcp.setProtocol(McpDefaults.PROTOCOL_HTTP);
        mcp.setStatus(McpDefaults.STATUS_ENABLED);
        mcp.setProbeStatus(ProbeStatus.UNVERIFIED);
        when(remoteMcpService.listEnabled()).thenReturn(List.of(mcp));

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getMcpServers()).hasSize(1);
        assertThat(body.getMcpServers().get(0).getId()).isEqualTo("m1");
    }

    private static RemoteKnowledgeConnection knowledge(String id, ProbeStatus status) {
        RemoteKnowledgeConnection row = new RemoteKnowledgeConnection();
        row.setId(id);
        row.setName(id);
        row.setType(RemoteKnowledgeType.RAGFLOW.getValue());
        row.setBaseUrl("https://rag.example");
        row.setApiKey("key");
        row.setEnabled(true);
        row.setProbeStatus(status);
        return row;
    }

    private static EvaluationConnection evaluation(String id, ProbeStatus status) {
        EvaluationConnection row = new EvaluationConnection();
        row.setId(id);
        row.setName(id);
        row.setType(EvaluationConnection.TYPE_LANGFUSE);
        row.setBaseUrl("https://lf.example");
        row.setSecretKey("sk");
        row.setEnabled(true);
        row.setProjects(List.of(PROJECT));
        row.setProbeStatus(status);
        return row;
    }
}
