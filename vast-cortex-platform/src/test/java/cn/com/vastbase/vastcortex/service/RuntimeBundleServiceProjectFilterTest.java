package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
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
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 知识 / MCP：无项目标注 → 全项目下发；有标注 → 仅标注项目；探活过滤仍生效。
 */
@ExtendWith(MockitoExtension.class)
class RuntimeBundleServiceProjectFilterTest {

    private static final String PROJECT = "ai-ops";
    private static final String OTHER = "other";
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
        lenient().when(systemModelService.assignedForProject(any(), any())).thenReturn(Optional.empty());
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(Map.of());
        when(remoteMcpService.listProjectAnnotations()).thenReturn(Map.of());
        lenient().when(evaluationService.listEnabledForProject(any())).thenReturn(List.of());
    }

    @Test
    void knowledgeWithoutAnnotationDeliveredToAnyProject() {
        RemoteKnowledgeConnection open = knowledge("k-open", ProbeStatus.OK);
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of(open));
        when(remoteMcpService.listEnabled()).thenReturn(List.of());

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getKnowledge()).extracting(k -> k.getId()).containsExactly("k-open");
    }

    @Test
    void knowledgeAnnotatedOnlyForMatchingProject() {
        RemoteKnowledgeConnection matched = knowledge("k-match", ProbeStatus.OK);
        RemoteKnowledgeConnection other = knowledge("k-other", ProbeStatus.OK);
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of(matched, other));
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(Map.of(
                "k-match", List.of(PROJECT),
                "k-other", List.of(OTHER)));
        when(remoteMcpService.listEnabled()).thenReturn(List.of());

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getKnowledge()).extracting(k -> k.getId()).containsExactly("k-match");
    }

    @Test
    void mcpAnnotatedOnlyForMatchingProject() {
        RemoteMcpEndpoint open = mcp("m-open");
        RemoteMcpEndpoint matched = mcp("m-match");
        RemoteMcpEndpoint other = mcp("m-other");
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of());
        when(remoteMcpService.listEnabled()).thenReturn(List.of(open, matched, other));
        when(remoteMcpService.listProjectAnnotations()).thenReturn(Map.of(
                "m-match", List.of(PROJECT),
                "m-other", List.of(OTHER)));

        RuntimeBundleResponse body = runtimeBundleService.load(PROJECT, GATEWAY);

        assertThat(body.getMcpServers()).extracting(m -> m.getId()).containsExactly("m-open", "m-match");
    }

    @Test
    void blankProjectOnlyGetsUnannotatedResources() {
        RemoteKnowledgeConnection open = knowledge("k-open", ProbeStatus.OK);
        RemoteKnowledgeConnection scoped = knowledge("k-scoped", ProbeStatus.OK);
        when(remoteKnowledgeService.listEnabled()).thenReturn(List.of(open, scoped));
        when(remoteKnowledgeService.listProjectAnnotations()).thenReturn(Map.of(
                "k-scoped", List.of(PROJECT)));
        when(remoteMcpService.listEnabled()).thenReturn(List.of());

        RuntimeBundleResponse body = runtimeBundleService.load("  ", GATEWAY);

        assertThat(body.getKnowledge()).extracting(k -> k.getId()).containsExactly("k-open");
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

    private static RemoteMcpEndpoint mcp(String id) {
        RemoteMcpEndpoint row = new RemoteMcpEndpoint();
        row.setId(id);
        row.setName(id);
        row.setEndpoint("https://mcp.example/" + id);
        row.setProtocol(McpDefaults.PROTOCOL_HTTP);
        row.setStatus(McpDefaults.STATUS_ENABLED);
        return row;
    }
}
