package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * Skill 管理面条目（随包内置 / 运行期覆盖合成后）。
 */
@Schema(description = "Skill 管理面条目（随包内置 / 运行期覆盖合成后）")
public class SkillViewResponse {

    @Schema(description = "技能名", example = "placeholder")
    private String name;

    @Schema(description = "技能描述")
    private String description;

    @Schema(description = "生效来源：bundled 或 runtime", example = "bundled")
    private String source;

    @Schema(description = "是否启用")
    private boolean enabled;

    @Schema(description = "metadata_json 规范化后的形状")
    private Map<String, Object> metadata;

    public static SkillViewResponse from(OverlaySkillCatalog.SkillView view) {
        SkillViewResponse r = new SkillViewResponse();
        r.name = view.name();
        r.description = view.description();
        r.source = view.source();
        r.enabled = view.enabled();
        r.metadata = view.metadata();
        return r;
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

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }
}
