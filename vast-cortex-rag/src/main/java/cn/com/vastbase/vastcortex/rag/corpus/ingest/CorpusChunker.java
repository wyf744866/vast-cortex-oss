package cn.com.vastbase.vastcortex.rag.corpus.ingest;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import org.springframework.ai.document.Document;

import java.util.List;

/**
 * 单语料向量切块策略。仅向量 ingest 使用；每种需向量化的知识库实现一份。
 */
public interface CorpusChunker {

    CorpusKey corpusKey();

    /** 对 loader 产出的（已打代际标识的）源文档做向量切块。 */
    List<Document> chunk(List<Document> docs);
}
