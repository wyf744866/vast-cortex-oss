package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * HITL 工具确认项：回传给 AgentScope {@code ConfirmResult}。
 */
@Schema(description = "工具调用确认项")
public class AgentSessionConfirmItem {

    @NotBlank
    @Schema(description = "工具调用 id（来自 require_user_confirm）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @NotBlank
    @Schema(description = "工具名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "工具入参；应回传 require_user_confirm 中的 input")
    private Map<String, Object> input;

    @Schema(description = "是否允许执行", requiredMode = Schema.RequiredMode.REQUIRED)
    private boolean confirmed;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Map<String, Object> getInput() {
        return input;
    }

    public void setInput(Map<String, Object> input) {
        this.input = input;
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public void setConfirmed(boolean confirmed) {
        this.confirmed = confirmed;
    }
}
