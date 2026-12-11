package cn.com.vastbase.vastcortex.agent.session.history.service;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionModelBinding;

import java.util.List;
import java.util.Optional;

/**
 * 控制台会话展示层服务：落库、查询、删除、保留量淘汰。
 */
public interface AgentSessionHistoryService {

    boolean isHistoryEnabled();

    /**
     * 开流前：upsert 控制台会话 + 写 user 消息；更新会话当前选用；仅新建会话时触发会话级淘汰。
     * 失败向上抛（Controller 不开流）。来源固定为 {@code console}。
     */
    void beginTurn(
            String tenantId,
            String userId,
            String sessionId,
            String message,
            String scenarioId,
            String modelId);

    /**
     * 同 {@link #beginTurn(String, String, String, String, String, String)}，可指定会话来源
     * （{@code console} / {@code agui} / {@code agent_protocol}）。
     */
    void beginTurn(
            String tenantId,
            String userId,
            String sessionId,
            String message,
            String scenarioId,
            String modelId,
            String source);

    /**
     * 读取会话当前选用的目录模型 id。
     *
     * @return {@code null} 若会话不存在或跟随 default
     */
    String getModelId(String tenantId, String userId, String sessionId);

    /**
     * 一次查询会话模型绑定。
     *
     * @return empty 若会话不存在；present 时 {@code modelId} 可为 null（跟随 default）
     */
    Optional<SessionModelBinding> findSessionModelBinding(
            String tenantId, String userId, String sessionId);

    /**
     * 读取会话编排 Agent 绑定（不限 source；控制台路径使用）。
     *
     * @return empty 若会话不存在；present 时可能未绑定
     */
    Optional<SessionAgentBinding> findSessionAgentBinding(
            String tenantId, String userId, String sessionId);

    /**
     * 按来源读取编排绑定；source 不匹配视为不存在。
     */
    Optional<SessionAgentBinding> findSessionAgentBinding(
            String tenantId, String userId, String sessionId, String source);

    /**
     * 首轮绑定编排 Agent：写入 agent_id 与 config_snapshot（仅未绑定时）。
     */
    void bindAgentIfAbsent(
            String tenantId,
            String userId,
            String sessionId,
            String agentId,
            AgentDefinitionConfig configSnapshot);

    /**
     * 按来源绑定；会话不存在或 source 不匹配时忽略。
     */
    void bindAgentIfAbsent(
            String tenantId,
            String userId,
            String sessionId,
            String agentId,
            AgentDefinitionConfig configSnapshot,
            String source);

    /**
     * 流终止后：写 assistant 消息（含本轮 modelId）+ 更新 preview + 消息级淘汰。失败只打日志。
     */
    void finishTurn(
            String tenantId,
            String userId,
            String sessionId,
            String content,
            Integer thinkingMs,
            List<AgentToolStepSnapshot> toolSteps,
            String scenarioId,
            String modelId,
            FinishReason finishReason,
            String errorCode,
            String errorMessage);

    /**
     * HITL resume 终态：回填最近一条 assistant，不新增气泡（协议两轮 run、历史一条回复）。
     */
    void finishResumeTurn(
            String tenantId,
            String userId,
            String sessionId,
            String content,
            Integer thinkingMs,
            List<AgentToolStepSnapshot> toolSteps,
            String scenarioId,
            String modelId,
            FinishReason finishReason,
            String errorCode,
            String errorMessage);

    /**
     * 将会话内 {@code finish_reason=asking} 收口为 {@code done}（清 HITL 载荷，保留工具占位）。
     * resume 受理后立刻调用，避免刷新再次弹出确认。
     */
    void resolveAskingMessages(String tenantId, String userId, String sessionId);

    /** 控制台会话列表（固定 {@code source=console}）。 */
    List<AgentSessionMetaRecord> listSessions(String tenantId, String userId, int limit);

    /**
     * 按来源列会话。{@code source} 须为已知取值（{@code console}/{@code agui}/{@code agent_protocol}）。
     */
    List<AgentSessionMetaRecord> listSessionsBySource(
            String tenantId, String userId, String source, int limit);

    /**
     * @return {@code null} 若会话不存在（含跨用户 / 非控制台）；空列表表示会话存在但尚无消息
     */
    List<AgentSessionMessageRecord> listMessages(
            String tenantId, String userId, String sessionId, int limit);

    /**
     * 按来源读消息。
     *
     * @return {@code null} 若会话不存在或不属于该来源；空列表表示存在但尚无消息
     */
    List<AgentSessionMessageRecord> listMessagesBySource(
            String tenantId, String userId, String sessionId, String source, int limit);

    boolean existsSession(String tenantId, String userId, String sessionId);

    /** 指定来源下会话是否存在。 */
    boolean existsSessionBySource(String tenantId, String userId, String sessionId, String source);

    /**
     * @return false 若会话不存在（含跨用户）
     */
    boolean updatePinned(String tenantId, String userId, String sessionId, boolean pinned);

    /**
     * @return false 若会话不存在
     */
    boolean updateTitle(String tenantId, String userId, String sessionId, String title);

    /**
     * 删除会话 + AgentState。
     *
     * @return false 若会话不存在
     */
    boolean deleteSession(String tenantId, String userId, String sessionId);

    /**
     * 仅清理 AgentState 槽位（不删业务会话行）。删 API Key 前清理 Public 会话状态时使用。
     */
    void deleteAgentStateSlot(String tenantId, String userId, String sessionId);

    /** 置顶数超限。 */
    final class PinnedLimitExceededException extends RuntimeException {
        public PinnedLimitExceededException(String message) {
            super(message);
        }
    }
}
