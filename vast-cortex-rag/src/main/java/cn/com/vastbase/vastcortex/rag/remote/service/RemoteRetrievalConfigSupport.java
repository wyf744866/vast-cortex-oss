package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 检索参数校验与归一化（试搜 / Agent 绑定 / RetrieveService 共用）。
 * 不落连接表；返回「仅含显式字段」的配置，全空则 null。
 */
@Component
public class RemoteRetrievalConfigSupport {

    private static final String TOP_K_RANGE =
            "retrievalConfig.topK must be between 1 and " + RemoteKnowledgeDefaults.RETRIEVAL_TOP_K_MAX;
    private static final String SIMILARITY_RANGE =
            "retrievalConfig.similarityThreshold must be between 0 and 1";
    private static final String RESULT_CHARS_RANGE =
            "retrievalConfig.resultMaxChars must be between 1 and "
                    + RemoteKnowledgeDefaults.RESULT_MAX_CHARS_MAX;

    private final RemoteKnowledgeAdapterRegistry adapterRegistry;

    public RemoteRetrievalConfigSupport(RemoteKnowledgeAdapterRegistry adapterRegistry) {
        this.adapterRegistry = adapterRegistry;
    }

    /**
     * @param type 连接类型；空白按 ragflow
     * @param raw  调用方传入，可为 null
     * @return 归一化后的稀疏配置；全缺省则 null
     */
    public RemoteRetrievalConfig normalizeOrNull(String type, RemoteRetrievalConfig raw) {
        if (raw == null) {
            return null;
        }
        validateGeneralFields(raw);
        String resolvedType = type;
        if (resolvedType == null || resolvedType.isBlank()) {
            resolvedType = RemoteKnowledgeType.RAGFLOW.getValue();
        }
        RemoteKnowledgeAdapter adapter = adapterRegistry.requireSupported(resolvedType.trim());
        Map<String, Object> normalizedExtra = adapter.normalizeExtra(raw.getExtra());
        RemoteRetrievalConfig stored = new RemoteRetrievalConfig();
        stored.setTopK(raw.getTopK());
        stored.setSimilarityThreshold(raw.getSimilarityThreshold());
        stored.setResultMaxChars(raw.getResultMaxChars());
        stored.setExtra(normalizedExtra);
        boolean emptyExtra = normalizedExtra == null || normalizedExtra.isEmpty();
        if (stored.getTopK() == null
                && stored.getSimilarityThreshold() == null
                && stored.getResultMaxChars() == null
                && emptyExtra) {
            return null;
        }
        return stored;
    }

    private static void validateGeneralFields(RemoteRetrievalConfig config) {
        Integer topK = config.getTopK();
        if (topK != null && (topK < 1 || topK > RemoteKnowledgeDefaults.RETRIEVAL_TOP_K_MAX)) {
            throw new VastCortexBadRequestException(TOP_K_RANGE);
        }
        Double threshold = config.getSimilarityThreshold();
        if (threshold != null && (!Double.isFinite(threshold) || threshold < 0.0 || threshold > 1.0)) {
            throw new VastCortexBadRequestException(SIMILARITY_RANGE);
        }
        Integer maxChars = config.getResultMaxChars();
        if (maxChars != null
                && (maxChars < 1 || maxChars > RemoteKnowledgeDefaults.RESULT_MAX_CHARS_MAX)) {
            throw new VastCortexBadRequestException(RESULT_CHARS_RANGE);
        }
    }
}
