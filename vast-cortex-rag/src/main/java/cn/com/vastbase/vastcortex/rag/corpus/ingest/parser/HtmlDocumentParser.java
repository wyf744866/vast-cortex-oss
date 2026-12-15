package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.jsoup.Jsoup;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * HTML：用 Jsoup 抽取可读正文，去掉脚本与标签。
 */
@Component
public class HtmlDocumentParser implements DocumentParser {

    @Override
    public List<String> extensions() {
        return List.of("html", "htm");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        String html = Files.readString(file.absolutePath(), StandardCharsets.UTF_8);
        if (html == null || html.isBlank()) {
            return List.of();
        }
        String text = Jsoup.parse(html).text();
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(new Document(text.trim(), Map.of(
                "file", file.fileName(),
                "relative_path", file.relativePath())));
    }
}
