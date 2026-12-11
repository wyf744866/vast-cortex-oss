package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.AguiResume;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 控制台测一测开流请求（JWT + {@code X-Session-Id}）。
 * <p>
 * 出站 SSE 为 AG-UI 事件；HITL 用 {@code resume[]}，不再接受 {@code confirmResults}。
 */
@Schema(description = "控制台测一测开流请求（AG-UI 语义）")
public class AgentSessionRequest {

    @NotBlank
    @Size(max = AgentSessionConstants.SESSION_RUN_ID_MAX_CHARS)
    @Schema(description = "本轮 runId（客户端生成，与 RUN_STARTED 对齐）",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "r-uuid")
    private String runId;

    @Size(max = AgentSessionConstants.SESSION_MESSAGE_MAX_CHARS)
    @Schema(description = "用户消息快捷字段；服务端包成单条 user messages[]。"
            + "与 messages / resume 至少提供其一。",
            example = "你好")
    private String message;

    @Valid
    @Size(max = AgentSessionConstants.SESSION_MESSAGES_MAX_COUNT)
    @Schema(description = "AG-UI messages；有值时优先于 message 快捷字段。"
            + "服务端有 memory 时只取最后一条 user。")
    private List<AguiMessage> messages;

    @Valid
    @Size(max = AgentSessionConstants.SESSION_RESUME_MAX_COUNT)
    @Schema(description = "AG-UI HITL resume[]；payload.approved 表示批准/拒绝。"
            + "须覆盖上一轮全部未决 interrupt。")
    private List<AguiResume> resume;

    @Schema(description = "场景标识；仅 probe 路径；编排会话禁止。"
            + "省略时宿主可见全部 Skill", example = "knowledge_qa")
    private String scenarioId;

    @Schema(description = "目录 chat 模型 id；仅 probe；编排会话禁止。"
            + "省略则跟随会话当前选用或系统 default。",
            example = "mdl_xxx")
    private String modelId;

    @Schema(description = "编排 Agent id；首轮绑定后会话锁定该定义快照，不可与 scenarioId / modelId 同传。")
    private String agentId;

    /**
     * 旧 HITL 字段；若非空则开流前直接 400（迁移期显式拒绝，避免静默忽略）。
     */
    @Valid
    @Size(max = AgentSessionConstants.SESSION_CONFIRM_RESULTS_MAX_COUNT)
    @Schema(description = "已废弃：请改用 resume[]。携带非空时返回 400。", deprecated = true)
    private List<AgentSessionConfirmItem> confirmResults;

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<AguiMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<AguiMessage> messages) {
        this.messages = messages;
    }

    public List<AguiResume> getResume() {
        return resume;
    }

    public void setResume(List<AguiResume> resume) {
        this.resume = resume;
    }

    public String getScenarioId() {
        return scenarioId;
    }

    public void setScenarioId(String scenarioId) {
        this.scenarioId = scenarioId;
    }

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public List<AgentSessionConfirmItem> getConfirmResults() {
        return confirmResults;
    }

    public void setConfirmResults(List<AgentSessionConfirmItem> confirmResults) {
        this.confirmResults = confirmResults;
    }
}
