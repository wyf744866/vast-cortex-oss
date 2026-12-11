package cn.com.vastbase.vastcortex.rag.eval;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.api.SearchPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 手册检索 eval：对金标逐条调用 {@link KnowledgeRetrieve#search(KnowledgeQuery, SearchPolicy)}，汇总 hit@k / 噪声率。
 * 仅在 {@code vast-cortex.rag.eval.enabled=true} 时装配（dev/local 旁路，不上生产默认）。
 */
@Service
@ConditionalOnProperty(name = "vast-cortex.rag.eval.enabled", havingValue = "true")
public class ManualRetrieveEvalService {

    public static final String DEFAULT_GOLD_CLASSPATH = "manual-eval/gold.json";

    private final KnowledgeRetrieve knowledgeRetrieve;
    private final ObjectMapper objectMapper;

    @Autowired
    public ManualRetrieveEvalService(KnowledgeRetrieve knowledgeRetrieve, ObjectMapper objectMapper) {
        this.knowledgeRetrieve = knowledgeRetrieve;
        this.objectMapper = objectMapper;
    }

    /** 使用 classpath 默认金标。 */
    public ManualEvalReport evaluateDefaultGold() throws IOException {
        return evaluate(loadClasspathGold());
    }

    public ManualEvalReport evaluate(List<ManualEvalGoldCase> cases) {
        if (cases == null || cases.isEmpty()) {
            throw new IllegalArgumentException("gold cases must not be empty");
        }
        List<ManualEvalCaseResult> results = new ArrayList<>();
        int noisyBlocks = 0;
        int totalBlocks = 0;
        for (ManualEvalGoldCase gold : cases) {
            if (gold == null || gold.id() == null || gold.id().isBlank()) {
                throw new IllegalArgumentException("gold case id is required");
            }
            if (gold.query() == null || gold.query().isBlank()) {
                throw new IllegalArgumentException("gold case query is required: " + gold.id());
            }
            String version = gold.targetVersion() == null ? "" : gold.targetVersion();
            Map<String, String> filters = new java.util.HashMap<>();
            if (!version.isBlank()) {
                filters.put("target_version", version.trim());
            }
            RetrievalHit hit = knowledgeRetrieve.search(
                    new KnowledgeQuery(BundledCorpusKeys.MANUAL, gold.query(), filters),
                    SearchPolicy.CONVERT_MANUAL);
            String content = hit == null || hit.content() == null ? "" : hit.content();
            int hitCount = hit == null ? 0 : hit.hitCount();
            List<String> matched = ManualEvalMetrics.matchedExpect(content, gold.expectAny());
            boolean isHit = !matched.isEmpty();
            int[] noise = ManualEvalMetrics.countNoisyBlocks(content);
            noisyBlocks += noise[0];
            totalBlocks += noise[1];
            boolean noisy = noise[0] > 0;
            results.add(new ManualEvalCaseResult(
                    gold.id(),
                    gold.query(),
                    version,
                    gold.docType() == null ? "" : gold.docType(),
                    isHit,
                    hitCount,
                    noisy,
                    matched,
                    ManualEvalMetrics.preview(content)));
        }
        return ManualEvalMetrics.aggregate(results, noisyBlocks, totalBlocks);
    }

    public List<ManualEvalGoldCase> loadClasspathGold() throws IOException {
        ClassPathResource resource = new ClassPathResource(DEFAULT_GOLD_CLASSPATH);
        if (!resource.exists()) {
            throw new IOException("classpath gold not found: " + DEFAULT_GOLD_CLASSPATH);
        }
        try (InputStream in = resource.getInputStream()) {
            return objectMapper.readValue(in, new TypeReference<List<ManualEvalGoldCase>>() {
            });
        }
    }
}
