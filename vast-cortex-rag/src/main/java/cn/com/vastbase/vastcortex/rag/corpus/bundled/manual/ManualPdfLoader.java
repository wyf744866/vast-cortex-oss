package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusDocumentLoader;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * BUNDLED {@code manual}：{@code knowledge/manual/{version}/*.pdf}。
 */
@Component
public class ManualPdfLoader implements CorpusDocumentLoader {

    private final ManualTextCleaner cleaner;

    public ManualPdfLoader(ManualTextCleaner cleaner) {
        this.cleaner = cleaner;
    }

    @Override
    public CorpusKey corpusKey() {
        return BundledCorpusKeys.MANUAL;
    }

    @Override
    public List<Document> load(Path knowledgeRoot) throws IOException {
        return loadDirectory(knowledgeRoot, BundledCorpusKeys.MANUAL_DIRECTORY);
    }

    public List<Document> loadDirectory(Path knowledgeRoot, String directoryName) throws IOException {
        List<Document> out = new ArrayList<>();
        Path manualRoot = knowledgeRoot.resolve(directoryName);
        if (!Files.isDirectory(manualRoot)) {
            return out;
        }
        try (Stream<Path> versions = Files.list(manualRoot)) {
            List<Path> versionDirs = versions.filter(Files::isDirectory).toList();
            for (Path versionDir : versionDirs) {
                String version = versionDir.getFileName().toString();
                if (version.startsWith(".")) {
                    continue;
                }
                try (Stream<Path> pdfs = Files.list(versionDir)) {
                    List<Path> pdfFiles = pdfs
                            .filter(p -> isIngestiblePdf(version, p))
                            .toList();
                    for (Path pdf : pdfFiles) {
                        String fileName = pdf.getFileName().toString();
                        Map<String, Object> baseMeta = new HashMap<>();
                        baseMeta.put("target_version", version);
                        baseMeta.put("doc_type", StructuredPdfLoader.inferDocType(fileName));
                        baseMeta.put("file", fileName);
                        out.addAll(StructuredPdfLoader.loadPdf(pdf, baseMeta, cleaner));
                    }
                }
            }
        }
        return out;
    }

    private static boolean isIngestiblePdf(String versionDirName, Path pdfPath) {
        String fileName = pdfPath.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return false;
        }
        String relative = versionDirName + "/" + fileName;
        return !CorpusFileStore.isHiddenOrTempRelativePath(relative);
    }
}
