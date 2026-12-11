package cn.com.vastbase.vastcortex.rag.remote.model;

import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 连接级检索参数。库内可空字段表示「使用缺省」；{@link #effective()} 合并代码常量。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteRetrievalConfig {

    private Integer topK;
    private Double similarityThreshold;
    private Integer resultMaxChars;
    private Map<String, Object> extra = new LinkedHashMap<>();

    public Integer getTopK() {
        return topK;
    }

    public void setTopK(Integer topK) {
        this.topK = topK;
    }

    public Double getSimilarityThreshold() {
        return similarityThreshold;
    }

    public void setSimilarityThreshold(Double similarityThreshold) {
        this.similarityThreshold = similarityThreshold;
    }

    public Integer getResultMaxChars() {
        return resultMaxChars;
    }

    public void setResultMaxChars(Integer resultMaxChars) {
        this.resultMaxChars = resultMaxChars;
    }

    public Map<String, Object> getExtra() {
        return extra;
    }

    public void setExtra(Map<String, Object> extra) {
        if (extra == null) {
            this.extra = new LinkedHashMap<>();
            return;
        }
        this.extra = new LinkedHashMap<>(extra);
    }

    /** 与缺省值合并后的生效配置（不修改本实例）。 */
    public RemoteRetrievalConfig effective() {
        RemoteRetrievalConfig out = new RemoteRetrievalConfig();
        out.topK = Objects.requireNonNullElse(topK, RemoteKnowledgeDefaults.RETRIEVAL_TOP_K_DEFAULT);
        out.similarityThreshold = Objects.requireNonNullElse(similarityThreshold, RemoteKnowledgeDefaults.SIMILARITY_THRESHOLD_DEFAULT);
        out.resultMaxChars = Objects.requireNonNullElse(resultMaxChars, RemoteKnowledgeDefaults.RESULT_MAX_CHARS_DEFAULT);
        out.extra = new LinkedHashMap<>(extra);
        return out;
    }

    public static RemoteRetrievalConfig empty() {
        return new RemoteRetrievalConfig();
    }
}
