package cn.com.vastbase.vastcortex.rag.corpus.ingest;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.policy.GenericTokenChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.policy.ManualPdfStructurePolicy;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.policy.RuleHeadingChunkPolicy;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * 按 {@link ChunkPolicyType} 分派整条 ingest 管线（读文件 → 源文档 → 向量块）。
 */
@Component
public class CorpusIngestPipeline {

    private final RuleHeadingChunkPolicy ruleHeading;
    private final ManualPdfStructurePolicy manualPdf;
    private final GenericTokenChunkPolicy genericToken;

    public CorpusIngestPipeline(
            RuleHeadingChunkPolicy ruleHeading,
            ManualPdfStructurePolicy manualPdf,
            GenericTokenChunkPolicy genericToken) {
        this.ruleHeading = ruleHeading;
        this.manualPdf = manualPdf;
        this.genericToken = genericToken;
    }

    public List<Document> ingest(Path knowledgeRoot, CorpusDefinition definition) throws IOException {
        ChunkPolicyType type = definition.chunkPolicy().type();
        return switch (type) {
            case RULE_HEADING -> ruleHeading.ingest(knowledgeRoot, definition);
            case MANUAL_PDF_STRUCTURE -> manualPdf.ingest(knowledgeRoot, definition);
            case GENERIC_TOKEN -> genericToken.ingest(knowledgeRoot, definition);
        };
    }
}
