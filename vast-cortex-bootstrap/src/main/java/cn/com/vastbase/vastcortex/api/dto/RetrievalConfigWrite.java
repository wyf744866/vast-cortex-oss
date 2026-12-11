package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 试搜 / 调用入参中的检索参数；字段省略 = 使用代码缺省（不落连接表）。
 */
@Schema(description = "远程知识检索参数（调用入参）")
public class RetrievalConfigWrite {

    @Schema(description = "返回条数 topK")
    private Integer topK;

    @Schema(description = "相似度阈值 0～1")
    private Double similarityThreshold;

    @Schema(description = "单条命中正文截断长度")
    private Integer resultMaxChars;

    @Schema(description = "类型专属参数；ragflow 仅 vectorSimilarityWeight")
    private Map<String, Object> extra;

    public RemoteRetrievalConfig toDomain() {
        RemoteRetrievalConfig config = new RemoteRetrievalConfig();
        config.setTopK(topK);
        config.setSimilarityThreshold(similarityThreshold);
        config.setResultMaxChars(resultMaxChars);
        if (extra != null) {
            config.setExtra(new LinkedHashMap<>(extra));
        }
        return config;
    }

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
        this.extra = extra;
    }
}
