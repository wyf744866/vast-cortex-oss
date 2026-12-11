package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.skill.install.SkillInstallService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * prepare 返回的草稿摘要。
 */
@Schema(description = "Skill 安装草稿摘要")
public class SkillInstallPrepareResponse {

    @Schema(description = "草稿 ID")
    private String draftId;

    @Schema(description = "过期时间（epoch 秒）")
    private long expiresAtEpochSec;

    @Schema(description = "Skill 名")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "包来源：upload / compose")
    private String packageSource;

    @Schema(description = "规范化 metadata")
    private Map<String, Object> metadata = new LinkedHashMap<>();

    @Schema(description = "requiredTools")
    private List<String> requiredTools = new ArrayList<>();

    @Schema(description = "knowledgeCorpora")
    private List<String> knowledgeCorpora = new ArrayList<>();

    @Schema(description = "enabled")
    private boolean enabled;

    @Schema(description = "runtime 是否已有同名")
    private boolean runtimeNameExists;

    @Schema(description = "附属资源文件数")
    private int resourceCount;

    public static SkillInstallPrepareResponse from(SkillInstallService.PrepareResult result) {
        SkillInstallPrepareResponse r = new SkillInstallPrepareResponse();
        r.draftId = result.draftId();
        r.expiresAtEpochSec = result.expiresAtEpochSec();
        r.name = result.name();
        r.description = result.description();
        r.packageSource = result.packageSource();
        if (result.metadata() != null) {
            r.metadata = new LinkedHashMap<>(result.metadata());
        }
        if (result.requiredTools() != null) {
            r.requiredTools = new ArrayList<>(result.requiredTools());
        }
        if (result.knowledgeCorpora() != null) {
            r.knowledgeCorpora = new ArrayList<>(result.knowledgeCorpora());
        }
        r.enabled = result.enabled();
        r.runtimeNameExists = result.runtimeNameExists();
        r.resourceCount = result.resourceCount();
        return r;
    }

    public String getDraftId() {
        return draftId;
    }

    public void setDraftId(String draftId) {
        this.draftId = draftId;
    }

    public long getExpiresAtEpochSec() {
        return expiresAtEpochSec;
    }

    public void setExpiresAtEpochSec(long expiresAtEpochSec) {
        this.expiresAtEpochSec = expiresAtEpochSec;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPackageSource() {
        return packageSource;
    }

    public void setPackageSource(String packageSource) {
        this.packageSource = packageSource;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }

    public List<String> getRequiredTools() {
        return requiredTools;
    }

    public void setRequiredTools(List<String> requiredTools) {
        this.requiredTools = requiredTools;
    }

    public List<String> getKnowledgeCorpora() {
        return knowledgeCorpora;
    }

    public void setKnowledgeCorpora(List<String> knowledgeCorpora) {
        this.knowledgeCorpora = knowledgeCorpora;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isRuntimeNameExists() {
        return runtimeNameExists;
    }

    public void setRuntimeNameExists(boolean runtimeNameExists) {
        this.runtimeNameExists = runtimeNameExists;
    }

    public int getResourceCount() {
        return resourceCount;
    }

    public void setResourceCount(int resourceCount) {
        this.resourceCount = resourceCount;
    }
}
