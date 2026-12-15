package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.springframework.ai.document.Document;

import java.io.IOException;
import java.util.List;

/**
 * 按扩展名将语料文件解析为源文档（切块前）。
 */
public interface DocumentParser {

    /** 本解析器负责的扩展名（小写、不含点），可多个。 */
    List<String> extensions();

    List<Document> parse(CorpusFileRef file) throws IOException;
}
