package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualChunkerTest {

    private ManualChunker newChunker() {
        return new ManualChunker(new RagProperties());
    }

    @Test
    void chunkEmptyOrNullReturnsEmpty() {
        ManualChunker chunker = newChunker();
        assertTrue(chunker.chunk(List.of()).isEmpty());
        assertTrue(chunker.chunk(null).isEmpty());
    }

    @Test
    void shortDocumentNotInflated() {
        ManualChunker chunker = newChunker();
        Document doc = new Document("短文档内容，不会超过切块阈值。", Map.of("target_version", "3.0.9"));
        List<Document> chunks = chunker.chunk(List.of(doc));
        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).getText().contains("短文档内容"));
        // metadata 透传到唯一子块
        assertEquals("3.0.9", chunks.get(0).getMetadata().get("target_version"));
    }

    @Test
    void longDocumentSplitWithMetadataPropagated() {
        ManualChunker chunker = newChunker();
        // 构造远超 chunkTokenSize(800) 的长文本，确保被切成多块。
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            sb.append("segment").append(i).append(' ');
        }
        Document doc = new Document(sb.toString(), Map.of(
                "target_version", "3.0.9",
                "doc_type", "compat"));
        List<Document> chunks = chunker.chunk(List.of(doc));
        assertTrue(chunks.size() > 1, "长文本应被切成多块");
        // 每个子块都继承源文档 metadata（target_version 是检索 filter 的硬约束，丢失会导致召回空）。
        for (Document c : chunks) {
            assertEquals("3.0.9", c.getMetadata().get("target_version"));
            assertEquals("compat", c.getMetadata().get("doc_type"));
        }
    }
}
