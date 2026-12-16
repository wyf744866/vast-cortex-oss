package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.TokenTextChunker;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetId;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetSupport;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChunkPresetStrategyTest {

    @Test
    void missingPresetUsesGeneralChunker() {
        RagProperties properties = new RagProperties();
        TokenTextChunker tokenChunker = new TokenTextChunker(properties);
        ChunkPresetDispatcher dispatcher = dispatcher(tokenChunker, mock(EmbeddingGateway.class));
        String text = "hello corpus preset ".repeat(20);
        List<Document> viaDispatcher = dispatcher.chunk(
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN), List.of(new Document(text)));
        List<Document> direct = tokenChunker.chunk(List.of(new Document(text)));
        assertEquals(direct.size(), viaDispatcher.size());
        assertEquals(direct.get(0).getText(), viaDispatcher.get(0).getText());
    }

    @Test
    void unknownPresetFailsWithoutChunking() {
        ChunkPresetDispatcher dispatcher = dispatcher(new TokenTextChunker(new RagProperties()), mock(EmbeddingGateway.class));
        ChunkPolicy policy = new ChunkPolicy(
                ChunkPolicyType.GENERIC_TOKEN, "{\"chunkPresetId\":\"raptor\"}");
        assertThrows(VastCortexBadRequestException.class,
                () -> dispatcher.chunk(policy, List.of(new Document("正文"))));
    }

    @Test
    void separatorSplitsOnDelimiterAndKeepsShortPieces() {
        List<Document> chunks = new SeparatorChunkPreset().chunk(List.of(doc("甲\n\n乙", "9")));
        assertEquals(2, chunks.size());
        assertEquals("甲", chunks.get(0).getText());
        assertEquals("乙", chunks.get(1).getText());
        assertEquals("9", chunks.get(0).getMetadata().get("file_id"));
    }

    @Test
    void qaPairsTableAndHeadings() {
        List<Document> pairs = new QaChunkPreset().chunk(List.of(new Document("""
                Q: 什么是事务
                A: 一组操作
                Q: 如何提交
                A: COMMIT
                """)));
        assertEquals(2, pairs.size());
        assertTrue(pairs.get(0).getText().contains("什么是事务"));
        assertTrue(pairs.get(0).getText().contains("一组操作"));
        assertTrue(pairs.get(1).getText().contains("COMMIT"));

        List<Document> table = new QaChunkPreset().chunk(List.of(new Document("""
                | 问题 | 答案 |
                | --- | --- |
                | 什么是事务 | 一组操作 |
                """)));
        assertEquals(1, table.size());
        assertTrue(table.get(0).getText().contains("Q: 什么是事务"));
        assertTrue(table.get(0).getText().contains("A: 一组操作"));

        List<Document> headings = new QaChunkPreset().chunk(List.of(new Document("""
                # 什么是事务

                一组原子操作。

                ## 如何提交

                执行 COMMIT。
                """)));
        assertEquals(2, headings.size());
        assertTrue(headings.get(0).getText().startsWith("Q: 什么是事务"));
        assertTrue(headings.get(1).getText().contains("COMMIT"));
    }

    @Test
    void bookMergesChildrenButNotNextChapter() {
        List<Document> chunks = new BookChunkPreset().chunk(List.of(new Document("""
                # 第一章
                开篇。

                ## 1.1
                内容甲。

                ## 1.2
                内容乙。

                # 第二章
                另章。
                """)));
        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).getText().contains("第一章"));
        assertTrue(chunks.get(0).getText().contains("1.1"));
        assertTrue(chunks.get(0).getText().contains("1.2"));
        assertTrue(chunks.get(1).getText().contains("第二章"));
        assertTrue(!chunks.get(1).getText().contains("1.1"));
    }

    @Test
    void lawsSplitsArticles() {
        List<Document> chunks = new LawsChunkPreset().chunk(List.of(new Document("""
                # 第一章 总则
                第一条 为了规范数据库使用。
                第二条 本法适用于生产系统。
                """)));
        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).getText().contains("第一条"));
        assertTrue(chunks.get(0).getText().contains("第一章 总则"));
        assertTrue(chunks.get(1).getText().contains("第二条"));
        assertTrue(!chunks.get(0).getText().contains("第二条"));
        assertTrue(!chunks.get(1).getText().contains("第一条"));
    }

    @Test
    void semanticMergesSimilarParagraphs() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(new float[] {1f, 0f});
        EmbeddingGateway gateway = gateway(model);
        ChunkPolicy policy = preset(ChunkPresetId.SEMANTIC);
        List<Document> chunks = dispatcher(new TokenTextChunker(new RagProperties()), gateway)
                .chunk(policy, List.of(new Document("alpha paragraph\n\nbeta paragraph")));
        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).getText().contains("alpha"));
        assertTrue(chunks.get(0).getText().contains("beta"));
    }

    @Test
    void semanticSplitsDissimilarParagraphs() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed("left topic")).thenReturn(new float[] {1f, 0f});
        when(model.embed("right topic")).thenReturn(new float[] {0f, 1f});
        List<Document> chunks = new SemanticChunkPreset(gateway(model))
                .chunk(List.of(new Document("left topic\n\nright topic")));
        assertEquals(2, chunks.size());
    }

    @Test
    void semanticWithoutEmbeddingDoesNotFallBack() {
        EmbeddingGateway gateway = mock(EmbeddingGateway.class);
        when(gateway.currentRuntime()).thenReturn(Optional.empty());
        ChunkPolicy policy = preset(ChunkPresetId.SEMANTIC);
        ChunkPresetDispatcher dispatcher = dispatcher(new TokenTextChunker(new RagProperties()), gateway);
        VastCortexLLMUnavailableException ex = assertThrows(
                VastCortexLLMUnavailableException.class,
                () -> dispatcher.chunk(policy, List.of(new Document("alpha\n\nbeta"))));
        assertTrue(ex.getMessage().contains("embedding"));
    }

    private static ChunkPresetDispatcher dispatcher(TokenTextChunker chunker, EmbeddingGateway gateway) {
        return new ChunkPresetDispatcher(chunker, gateway);
    }

    private static EmbeddingGateway gateway(EmbeddingModel model) {
        EmbeddingGateway gateway = mock(EmbeddingGateway.class);
        when(gateway.currentRuntime()).thenReturn(Optional.of(
                new EmbeddingRuntime("emb", "emb", model, null, 2)));
        return gateway;
    }

    private static ChunkPolicy preset(ChunkPresetId id) {
        return new ChunkPolicy(ChunkPolicyType.GENERIC_TOKEN, ChunkPresetSupport.write(null, id));
    }

    private static Document doc(String text, String fileId) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("file_id", fileId);
        return new Document(text, metadata);
    }
}
