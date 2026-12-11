package cn.com.vastbase.vastcortex.agent.tool.remote;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemoteKnowledgeSearchToolTest {

    @Test
    void schemaRequiresQueryAndDatasetWithoutRetrievalTuningParams() {
        RemoteKnowledgeSearchTool tool =
                new RemoteKnowledgeSearchTool(mock(RemoteKnowledgeRetrieveService.class), mock(RemoteKnowledgeService.class));
        assertNotNull(tool.getParameters().get("properties"));
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) tool.getParameters().get("properties");
        assertTrue(properties.containsKey("query"));
        assertTrue(properties.containsKey("dataset"));
        assertFalse(properties.containsKey("topK"));
        assertFalse(properties.containsKey("top_k"));
        assertFalse(properties.containsKey("threshold"));
        @SuppressWarnings("unchecked")
        List<String> required = (List<String>) tool.getParameters().get("required");
        assertTrue(required.contains("query"));
        assertTrue(required.contains("dataset"));
    }

    @Test
    void missingDatasetRejectedWithoutRetrieve() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, mock(RemoteKnowledgeService.class));
        AgentKnowledgeScope scope = scopeWithBindings(binding("c1", "d1", "DS1"));
        String text = call(tool, scope, Map.of("query", "q"));
        assertTrue(text.contains("dataset is required"));
        verify(retrieve, never()).retrieve(any(), any(), any(), any());
    }

    @Test
    void outOfSnapshotDatasetRejectedWithoutRetrieve() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, mock(RemoteKnowledgeService.class));
        AgentKnowledgeScope scope = scopeWithBindings(binding("c1", "d1", "DS1"));
        String text = call(tool, scope, Map.of("query", "q", "dataset", "other-id"));
        assertTrue(text.contains("dataset not in session knowledge scope"));
        verify(retrieve, never()).retrieve(any(), any(), any(), any());
    }

    @Test
    void passesBindingRetrievalConfigToRetrieve() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        when(retrieve.retrieve(eq("c1"), eq(List.of("d1")), eq("q"), any()))
                .thenReturn(List.of());
        RemoteKnowledgeService connections = mock(RemoteKnowledgeService.class);
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setId("c1");
        connection.setName("Prod");
        when(connections.get("c1")).thenReturn(connection);

        RemoteRetrievalConfig retrievalConfig = new RemoteRetrievalConfig();
        retrievalConfig.setTopK(7);
        RemoteKnowledgeBinding binding = RemoteKnowledgeBinding.of(
                "c1",
                List.of(RemoteDatasetRef.of("d1", "DS1")),
                retrievalConfig);
        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, connections);

        call(tool, scopeWithBindings(binding), Map.of("query", "q", "dataset", "DS1"));
        verify(retrieve).retrieve(eq("c1"), eq(List.of("d1")), eq("q"), eq(retrievalConfig));
    }

    @Test
    void failedConnectionExplainsUnavailableForSelectedDataset() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        when(retrieve.retrieve(eq("bad"), any(), eq("q"), isNull()))
                .thenThrow(RemoteKnowledgeUnavailableException.disabled());

        RemoteKnowledgeService connections = mock(RemoteKnowledgeService.class);
        when(connections.get("bad")).thenReturn(namedConnection("bad", "Bad"));

        AgentKnowledgeScope scope = scopeWithBindings(
                binding("ok", "d-ok", "OkDs"),
                binding("bad", "d-bad", "BadDs"));
        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, connections);

        String text = call(tool, scope, Map.of("query", "q", "dataset", "BadDs"));
        assertTrue(text.contains("不可用"));
        assertTrue(text.contains("全部远程连接均失败") || text.contains("[连接：Bad]"));
        verify(retrieve, never()).retrieve(eq("ok"), any(), any(), any());
    }

    @Test
    void allConnectionsFailExplainsClearly() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        when(retrieve.retrieve(any(), any(), any(), any()))
                .thenThrow(RemoteKnowledgeUnavailableException.upstream("down"));

        RemoteKnowledgeService connections = mock(RemoteKnowledgeService.class);
        when(connections.get("c1")).thenReturn(namedConnection("c1", "One"));

        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, connections);
        String text = call(
                tool,
                scopeWithBindings(binding("c1", "d1", "D1")),
                Map.of("query", "q", "dataset", "d1"));
        assertTrue(text.contains("全部远程连接均失败"));
    }

    @Test
    void truncatesLongCombinedOutput() {
        RemoteKnowledgeRetrieveService retrieve = mock(RemoteKnowledgeRetrieveService.class);
        List<RemoteHit> huge = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            RemoteHit hit = new RemoteHit();
            hit.setDocumentName("doc-" + i);
            hit.setDatasetId("d1");
            hit.setScore(0.5);
            hit.setContent("x".repeat(500));
            huge.add(hit);
        }
        when(retrieve.retrieve(any(), any(), any(), any())).thenReturn(huge);
        RemoteKnowledgeService connections = mock(RemoteKnowledgeService.class);
        when(connections.get("c1")).thenReturn(namedConnection("c1", "One"));

        RemoteKnowledgeSearchTool tool = new RemoteKnowledgeSearchTool(retrieve, connections);
        String text = call(
                tool,
                scopeWithBindings(binding("c1", "d1", "D1")),
                Map.of("query", "q", "dataset", "D1"));
        assertTrue(text.length() <= AgentKnowledgeConstants.REMOTE_SEARCH_OUTPUT_MAX_CHARS + 32);
        assertTrue(text.contains("truncated") || text.contains("…"));
    }

    private static RemoteKnowledgeBinding binding(String connectionId, String datasetId, String name) {
        return RemoteKnowledgeBinding.of(
                connectionId, List.of(RemoteDatasetRef.of(datasetId, name)));
    }

    private static AgentKnowledgeScope scopeWithBindings(RemoteKnowledgeBinding... bindings) {
        return new AgentKnowledgeScope(List.of(), List.of(bindings));
    }

    private static RemoteKnowledgeConnection namedConnection(String id, String name) {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setId(id);
        connection.setName(name);
        return connection;
    }

    private static RemoteHit hit(String doc, String datasetId, double score) {
        RemoteHit hit = new RemoteHit();
        hit.setDocumentName(doc);
        hit.setDatasetId(datasetId);
        hit.setScore(score);
        hit.setContent("body");
        return hit;
    }

    private static String call(RemoteKnowledgeSearchTool tool, AgentKnowledgeScope scope, Map<String, Object> input) {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .put(AgentKnowledgeScope.class, scope)
                .build();
        ToolCallParam param = ToolCallParam.builder()
                .toolUseBlock(new ToolUseBlock("id", tool.getName(), input))
                .input(input)
                .runtimeContext(ctx)
                .build();
        ToolResultBlock block = tool.callAsync(param).block();
        return extractText(block);
    }

    private static String extractText(ToolResultBlock block) {
        if (block == null || block.getOutput() == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (Object part : block.getOutput()) {
            if (part instanceof TextBlock text) {
                out.append(text.getText());
            }
        }
        return out.toString();
    }
}