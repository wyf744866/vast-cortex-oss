package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 更新场景知识库（部分字段）请求。
 */
@Schema(description = "更新场景知识库（部分字段）")
public class RagCorpusPatchRequest {

    @Schema(description = "显示名称")
    private String displayName;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "检索过滤维度键名列表")
    private List<String> filterKeys;

    @Schema(description = "切块策略类型",
            allowableValues = {"RULE_HEADING", "MANUAL_PDF_STRUCTURE", "GENERIC_TOKEN"})
    private String chunkPolicyType;

    @Schema(description = "切块策略 JSON 参数")
    private String chunkPolicyParams;

    @Schema(description = "MANAGED 分块预设；BUNDLED 忽略。保存后须再次入库才生效",
            allowableValues = {"general", "separator", "qa", "book", "laws", "semantic"})
    private String chunkPresetId;

    @Schema(description = "是否启用")
    private Boolean enabled;

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> getFilterKeys() {
        return filterKeys;
    }

    public void setFilterKeys(List<String> filterKeys) {
        this.filterKeys = filterKeys;
    }

    public String getChunkPolicyType() {
        return chunkPolicyType;
    }

    public void setChunkPolicyType(String chunkPolicyType) {
        this.chunkPolicyType = chunkPolicyType;
    }

    public String getChunkPolicyParams() {
        return chunkPolicyParams;
    }

    public void setChunkPolicyParams(String chunkPolicyParams) {
        this.chunkPolicyParams = chunkPolicyParams;
    }

    public String getChunkPresetId() {
        return chunkPresetId;
    }

    public void setChunkPresetId(String chunkPresetId) {
        this.chunkPresetId = chunkPresetId;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
