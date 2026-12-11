package cn.com.vastbase.vastcortex.rag.corpus.ingest;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import org.springframework.ai.document.Document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * 语料 Document 加载器，供向量化使用。每种需向量化的知识库实现一份。
 */
public interface CorpusDocumentLoader {

    CorpusKey corpusKey();

    List<Document> load(Path knowledgeRoot) throws IOException;
}
