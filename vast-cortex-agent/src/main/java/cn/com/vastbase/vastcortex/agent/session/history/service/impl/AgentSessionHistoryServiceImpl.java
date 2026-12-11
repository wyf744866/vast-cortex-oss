package cn.com.vastbase.vastcortex.agent.session.history.service.impl;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.session.history.AgentSessionHistoryConstants;
import cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMessage;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMeta;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionAgentBinding;
import cn.com.vastbase.vastcortex.agent.session.history.model.SessionModelBinding;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMessageMapper;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMetaMapper;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.utils.TextTruncate;
import cn.com.vastbase.vastcortex.common.utils.ValueNormalize;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * {@link AgentSessionHistoryService} 默认实现。原 AgentSessionHistoryRepository 逻辑（幂等插入、
 * 展示 DTO 组装、消息保留淘汰）全部上移至此（设计 D3）。
 * 事务边界经 {@code @Transactional}（2026-09-23 定案：无库部署形态废弃，mapper 缺失时装配直接失败、
 * fail fast，取代旧的运行时 no-op 降级）。
 */
@Service
public class AgentSessionHistoryServiceImpl implements AgentSessionHistoryService {

    private static final Logger log = LoggerFactory.getLogger(AgentSessionHistoryServiceImpl.class);

    /** MP wrapper 无 LIMIT 子句 API，经 {@code last()} 拼接（数值已在调用方 clamp/count 收敛，无注入面）。 */
    private static final String SQL_LIMIT = "LIMIT ";

    private final AgentSessionMetaMapper metaMapper;
    private final AgentSessionMessageMapper messageMapper;
    private final RuntimeContextAssembler assembler;
    private final AgentProperties.SessionHistory sessionHistory;
    /** AgentScope 自管表 vc_sessions 的删除钩子（动态 schema 表名，spec 约定不纳入 Mapper）。 */
    private final JdbcTemplate agentStateJdbc;
    private final AgentProperties agentProperties;

    public AgentSessionHistoryServiceImpl(
            AgentSessionMetaMapper metaMapper,
            AgentSessionMessageMapper messageMapper,
            DataSource dataSource,
            RuntimeContextAssembler assembler,
            AgentProperties agentProperties) {
        this.metaMapper = Objects.requireNonNull(metaMapper);
        this.messageMapper = Objects.requireNonNull(messageMapper);
        this.agentStateJdbc = new JdbcTemplate(Objects.requireNonNull(dataSource));
        this.assembler = assembler;
        this.agentProperties = agentProperties;
        this.sessionHistory = agentProperties.getSessionHistory();
    }

    /** 对外契约保留（Controller 响应体 / 会话接口门禁）；无库部署废弃后恒真。 */
    public boolean isHistoryEnabled() {
        return true;
    }

    /**
     * 开流前：upsert 会话 + 写 user 消息；更新会话当前选用；仅新建会话时触发会话级淘汰。
     * 失败向上抛（Controller 不开流），事务自然回滚。
     */
    @Override
    @Transactional
    public void beginTurn(
            String tenantId,
            String userId,
            String sessionId,
            String message,
            String scenarioId,
            String modelId) {
        beginTurn(tenantId, userId, sessionId, message, scenarioId, modelId, AgentSessionSource.CONSOLE);
    }

    @Override
    @Transactional
    public void beginTurn(
            String tenantId,
            String userId,
            String sessionId,
            String message,
            String scenarioId,
            String modelId,
            String source) {
        String resolvedSource = AgentSessionSource.requireKnown(source);
        String title = truncate(message, AgentSessionHistoryConstants.SESSION_TITLE_MAX_CHARS);
        String preview = truncate(message, AgentSessionHistoryConstants.SESSION_PREVIEW_MAX_CHARS);
        boolean created = insertSessionIfAbsent(
                tenantId, userId, sessionId, title, preview, scenarioId, resolvedSource);
        updateSessionModelId(tenantId, userId, sessionId, modelId, resolvedSource);
        insertMessage(
                tenantId,
                userId,
                sessionId,
                AgentSessionHistoryConstants.ROLE_USER,
                message,
                null,
                List.of(),
                scenarioId,
                null,
                null,
                null,
                null);
        if (created) {
            evictSessionsIfNeeded(tenantId, userId, resolvedSource);
        } else {
            updatePreviewScenarioAndTimestamp(
                    tenantId, userId, sessionId, preview, scenarioId, resolvedSource);
        }
    }

    @Override
    public String getModelId(String tenantId, String userId, String sessionId) {
        Optional<SessionModelBinding> binding = findSessionModelBinding(tenantId, userId, sessionId);
        return binding.map(SessionModelBinding::modelId).orElse(null);
    }

    @Override
    public Optional<SessionModelBinding> findSessionModelBinding(
            String tenantId, String userId, String sessionId) {
        AgentSessionMeta row = selectSession(tenantId, userId, sessionId,
                Wrappers.<AgentSessionMeta>lambdaQuery().select(AgentSessionMeta::getModelId));
        return row == null ? Optional.empty() : Optional.of(new SessionModelBinding(row.getModelId()));
    }

    @Override
    public Optional<SessionAgentBinding> findSessionAgentBinding(
            String tenantId, String userId, String sessionId) {
        AgentSessionMeta row = selectSession(tenantId, userId, sessionId,
                Wrappers.<AgentSessionMeta>lambdaQuery()
                        .select(AgentSessionMeta::getAgentId, AgentSessionMeta::getConfigSnapshot));
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(new SessionAgentBinding(row.getAgentId(), row.getConfigSnapshot()));
    }

    @Override
    public Optional<SessionAgentBinding> findSessionAgentBinding(
            String tenantId, String userId, String sessionId, String source) {
        String resolvedSource = AgentSessionSource.requireKnown(source);
        AgentSessionMeta row = selectSessionBySource(
                tenantId,
                userId,
                sessionId,
                resolvedSource,
                Wrappers.<AgentSessionMeta>lambdaQuery()
                        .select(AgentSessionMeta::getAgentId, AgentSessionMeta::getConfigSnapshot));
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(new SessionAgentBinding(row.getAgentId(), row.getConfigSnapshot()));
    }

    @Override
    @Transactional
    public void bindAgentIfAbsent(
            String tenantId,
            String userId,
            String sessionId,
            String agentId,
            AgentDefinitionConfig configSnapshot) {
        bindAgentIfAbsent(
                tenantId, userId, sessionId, agentId, configSnapshot, AgentSessionSource.CONSOLE);
    }

    @Override
    @Transactional
    public void bindAgentIfAbsent(
            String tenantId,
            String userId,
            String sessionId,
            String agentId,
            AgentDefinitionConfig configSnapshot,
            String source) {
        String resolvedSource = AgentSessionSource.requireKnown(source);
        AgentSessionMeta current = selectSessionBySource(
                tenantId,
                userId,
                sessionId,
                resolvedSource,
                Wrappers.<AgentSessionMeta>lambdaQuery());
        if (current == null) {
            return;
        }
        if (current.getAgentId() != null && !current.getAgentId().isBlank()) {
            return;
        }
        current.setAgentId(agentId);
        current.setConfigSnapshot(configSnapshot);
        metaMapper.update(
                current,
                sessionScope(tenantId, userId, sessionId)
                        .eq(AgentSessionMeta::getSource, resolvedSource));
    }

    /**
     * 流终止后：写 assistant 消息（含本轮 modelId）+ 更新 preview + 消息级淘汰。失败只打日志。
     * catch 在事务方法内会吞掉回滚标记，须显式 setRollbackOnly（等价旧「事务外 catch」语义）。
     */
    @Override
    @Transactional
    public void finishTurn(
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
            String errorMessage) {
        try {
            persistAssistantTurn(
                    tenantId, userId, sessionId, content, thinkingMs, toolSteps,
                    scenarioId, modelId, finishReason, errorCode, errorMessage);
        } catch (RuntimeException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            log.warn(
                    "failed to persist assistant message tenantId={} userId={} sessionId={}",
                    tenantId,
                    userId,
                    sessionId,
                    e);
        }
    }

    @Override
    @Transactional
    public void finishResumeTurn(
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
            String errorMessage) {
        try {
            if (!updateLatestAssistant(
                    tenantId, userId, sessionId, content, thinkingMs, toolSteps,
                    scenarioId, modelId, finishReason, errorCode, errorMessage)) {
                persistAssistantTurn(
                        tenantId, userId, sessionId, content, thinkingMs, toolSteps,
                        scenarioId, modelId, finishReason, errorCode, errorMessage);
            }
        } catch (RuntimeException e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            log.warn(
                    "failed to persist resume assistant message tenantId={} userId={} sessionId={}",
                    tenantId,
                    userId,
                    sessionId,
                    e);
        }
    }

    @Override
    public List<AgentSessionMetaRecord> listSessions(String tenantId, String userId, int limit) {
        return listSessionsBySource(tenantId, userId, AgentSessionSource.CONSOLE, limit);
    }

    @Override
    public List<AgentSessionMetaRecord> listSessionsBySource(
            String tenantId, String userId, String source, int limit) {
        String resolvedSource = AgentSessionSource.requireKnown(source);
        int clamped = ValueNormalize.clamp(
                limit,
                AgentSessionHistoryConstants.SESSION_LIST_DEFAULT_LIMIT,
                AgentSessionHistoryConstants.SESSION_LIST_MAX_LIMIT);
        List<AgentSessionMeta> rows = metaMapper.selectList(Wrappers.<AgentSessionMeta>lambdaQuery()
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSource, resolvedSource)
                .orderByDesc(AgentSessionMeta::isPinned)
                .orderByDesc(AgentSessionMeta::getUpdatedAt)
                .last(SQL_LIMIT + clamped));
        List<AgentSessionMetaRecord> out = new ArrayList<>(rows.size());
        for (AgentSessionMeta row : rows) {
            out.add(toMetaRecord(row));
        }
        return out;
    }

    @Override
    public List<AgentSessionMessageRecord> listMessages(
            String tenantId, String userId, String sessionId, int limit) {
        return listMessagesBySource(
                tenantId, userId, sessionId, AgentSessionSource.CONSOLE, limit);
    }

    @Override
    public List<AgentSessionMessageRecord> listMessagesBySource(
            String tenantId, String userId, String sessionId, String source, int limit) {
        // null = 会话不存在 / 来源不匹配；空列表 = 会话存在但尚无消息
        if (!existsSessionBySource(tenantId, userId, sessionId, source)) {
            return null;
        }
        int clamped = ValueNormalize.clamp(
                limit,
                AgentSessionHistoryConstants.MESSAGE_LIST_DEFAULT_LIMIT,
                AgentSessionHistoryConstants.MESSAGE_LIST_MAX_LIMIT);
        List<AgentSessionMessage> newestFirst = messageMapper.selectList(
                Wrappers.<AgentSessionMessage>lambdaQuery()
                        .eq(AgentSessionMessage::getTenantId, tenantId)
                        .eq(AgentSessionMessage::getUserId, userId)
                        .eq(AgentSessionMessage::getSessionId, sessionId)
                        .orderByDesc(AgentSessionMessage::getId)
                        .last(SQL_LIMIT + clamped));
        // 窗口内非末条的 ASKING 视为已消化：读时收口，避免确认隐藏后工具步骤假「运行中」
        healSupersededAskingInWindow(newestFirst);
        List<AgentSessionMessageRecord> chronological = new ArrayList<>(newestFirst.size());
        for (AgentSessionMessage row : newestFirst) {
            chronological.add(new AgentSessionMessageRecord(
                    row.getId(),
                    row.getRole(),
                    row.getContent(),
                    row.getThinkingMs(),
                    row.getToolSteps(),
                    row.getScenarioId(),
                    row.getModelId(),
                    row.getFinishReason(),
                    row.getErrorCode(),
                    row.getErrorMessage(),
                    ValueNormalize.toEpochMs(row.getCreatedAt())));
        }
        Collections.reverse(chronological);
        return chronological;
    }

    @Override
    @Transactional
    public void resolveAskingMessages(String tenantId, String userId, String sessionId) {
        resolveAskingRows(tenantId, userId, sessionId, null);
    }

    @Override
    public boolean existsSession(String tenantId, String userId, String sessionId) {
        return existsConsoleSession(tenantId, userId, sessionId);
    }

    @Override
    public boolean existsSessionBySource(
            String tenantId, String userId, String sessionId, String source) {
        String resolvedSource = AgentSessionSource.requireKnown(source);
        return metaMapper.selectCount(sessionScope(tenantId, userId, sessionId)
                .eq(AgentSessionMeta::getSource, resolvedSource)) > 0;
    }

    private static AgentSessionMetaRecord toMetaRecord(AgentSessionMeta row) {
        return new AgentSessionMetaRecord(
                row.getSessionId(),
                nullToEmpty(row.getTitle()),
                nullToEmpty(row.getPreview()),
                row.getScenarioId(),
                row.getModelId(),
                row.getAgentId(),
                row.getConfigSnapshot(),
                row.isPinned(),
                ValueNormalize.toEpochMs(row.getUpdatedAt()),
                ValueNormalize.toEpochMs(row.getCreatedAt()),
                row.getSource() == null ? AgentSessionSource.CONSOLE : row.getSource());
    }

    /**
     * @return false 若会话不存在（含跨用户）
     */
    public boolean updatePinned(String tenantId, String userId, String sessionId, boolean pinned) {
        // MUST NOT 修改 updated_at：wrapper 只 set 指定列
        AgentSessionMeta current = selectConsoleSession(tenantId, userId, sessionId,
                Wrappers.<AgentSessionMeta>lambdaQuery().select(AgentSessionMeta::isPinned));
        if (current == null) {
            return false;
        }
        if (pinned && !current.isPinned()) {
            int max = sessionHistory.getPinnedMaxPerUser();
            if (max > 0 && countPinned(tenantId, userId) >= max) {
                throw new AgentSessionHistoryService.PinnedLimitExceededException(
                        "pinned sessions exceeded limit " + max);
            }
        }
        return metaMapper.update(null, Wrappers.<AgentSessionMeta>lambdaUpdate()
                .set(AgentSessionMeta::isPinned, pinned)
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId)
                .eq(AgentSessionMeta::getSource, AgentSessionSource.CONSOLE)) > 0;
    }

    /**
     * @return false 若会话不存在
     */
    public boolean updateTitle(String tenantId, String userId, String sessionId, String title) {
        if (!existsConsoleSession(tenantId, userId, sessionId)) {
            return false;
        }
        return metaMapper.update(null, Wrappers.<AgentSessionMeta>lambdaUpdate()
                .set(AgentSessionMeta::getTitle, title)
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId)
                .eq(AgentSessionMeta::getSource, AgentSessionSource.CONSOLE)) > 0;
    }

    /**
     * 删除会话 + AgentState。
     *
     * @return false 若会话不存在
     */
    @Override
    @Transactional
    public boolean deleteSession(String tenantId, String userId, String sessionId) {
        boolean removed = metaMapper.delete(consoleSessionScope(tenantId, userId, sessionId)) > 0;
        if (!removed) {
            return false;
        }
        String slotId = assembler.composeAgentStateSlotId(tenantId, userId, sessionId);
        deleteAgentStateBySlotId(slotId);
        return true;
    }

    @Override
    public void deleteAgentStateSlot(String tenantId, String userId, String sessionId) {
        String slotId = assembler.composeAgentStateSlotId(tenantId, userId, sessionId);
        deleteAgentStateBySlotId(slotId);
    }

    private void persistAssistantTurn(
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
            String errorMessage) {
        // 新 assistant 行落库前收口旧 ASKING，避免 resume 后刷新仍弹出确认
        resolveAskingMessages(tenantId, userId, sessionId);
        String safeContent = TextTruncate.silent(
                content, AgentSessionHistoryConstants.MESSAGE_CONTENT_MAX_CHARS);
        List<AgentToolStepSnapshot> steps = clampToolSteps(toolSteps);
        insertMessage(
                tenantId,
                userId,
                sessionId,
                AgentSessionHistoryConstants.ROLE_ASSISTANT,
                safeContent,
                thinkingMs,
                steps,
                scenarioId,
                modelId,
                finishReason == null ? null : finishReason.wireValue(),
                errorCode,
                errorMessage);
        touchPreviewAndTrim(tenantId, userId, sessionId, safeContent, scenarioId);
    }

    /** @return true 若已回填最近 assistant */
    private boolean updateLatestAssistant(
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
            String errorMessage) {
        AgentSessionMessage prior = messageMapper.selectOne(
                Wrappers.<AgentSessionMessage>lambdaQuery()
                        .eq(AgentSessionMessage::getTenantId, tenantId)
                        .eq(AgentSessionMessage::getUserId, userId)
                        .eq(AgentSessionMessage::getSessionId, sessionId)
                        .eq(AgentSessionMessage::getRole, AgentSessionHistoryConstants.ROLE_ASSISTANT)
                        .orderByDesc(AgentSessionMessage::getId)
                        .last(SQL_LIMIT + 1));
        if (prior == null || prior.getId() == null) {
            return false;
        }
        String safeContent = TextTruncate.silent(
                content, AgentSessionHistoryConstants.MESSAGE_CONTENT_MAX_CHARS);
        String priorContent = prior.getContent() == null ? "" : prior.getContent();
        if (!safeContent.isBlank()) {
            prior.setContent(priorContent.isBlank() ? safeContent : priorContent + safeContent);
        }
        if (thinkingMs != null) {
            prior.setThinkingMs(thinkingMs);
        }
        prior.setToolSteps(mergeResumeToolSteps(prior.getToolSteps(), clampToolSteps(toolSteps)));
        if (scenarioId != null && !scenarioId.isBlank()) {
            prior.setScenarioId(scenarioId.trim());
        }
        if (modelId != null && !modelId.isBlank()) {
            prior.setModelId(modelId.trim());
        }
        prior.setFinishReason(finishReason == null ? null : finishReason.wireValue());
        prior.setErrorCode(ValueNormalize.blankToNull(errorCode));
        prior.setErrorMessage(ValueNormalize.blankToNull(errorMessage));
        messageMapper.updateById(prior);
        messageMapper.update(
                null,
                Wrappers.<AgentSessionMessage>lambdaUpdate()
                        .set(AgentSessionMessage::getErrorCode, prior.getErrorCode())
                        .set(AgentSessionMessage::getErrorMessage, prior.getErrorMessage())
                        .eq(AgentSessionMessage::getId, prior.getId()));
        if (prior.getErrorCode() == null && prior.getErrorMessage() == null) {
            messageMapper.update(
                    null,
                    Wrappers.<AgentSessionMessage>lambdaUpdate()
                            .set(AgentSessionMessage::getErrorCode, null)
                            .set(AgentSessionMessage::getErrorMessage, null)
                            .eq(AgentSessionMessage::getId, prior.getId()));
        }
        String previewSource = prior.getContent() == null ? "" : prior.getContent();
        touchPreviewAndTrim(tenantId, userId, sessionId, previewSource, scenarioId);
        return true;
    }

    private void touchPreviewAndTrim(
            String tenantId, String userId, String sessionId, String safeContent, String scenarioId) {
        if (!safeContent.isBlank()) {
            String preview = truncate(safeContent, AgentSessionHistoryConstants.SESSION_PREVIEW_MAX_CHARS);
            updatePreviewScenarioAndTimestamp(tenantId, userId, sessionId, preview, scenarioId, null);
        }
        int max = sessionHistory.getMessageRetentionMaxPerSession();
        if (max > 0) {
            int trimmed = trimMessagesBeyond(tenantId, userId, sessionId, max);
            if (trimmed > 0) {
                log.info(
                        "agent session message retention trimmed tenantId={} userId={} sessionId={} deleted={}",
                        tenantId,
                        userId,
                        sessionId,
                        trimmed);
            }
        }
    }

    private static List<AgentToolStepSnapshot> clampToolSteps(List<AgentToolStepSnapshot> toolSteps) {
        List<AgentToolStepSnapshot> steps = toolSteps == null ? List.of() : toolSteps;
        if (steps.size() > AgentSessionHistoryConstants.MESSAGE_TOOL_STEPS_MAX_COUNT) {
            return new ArrayList<>(steps.subList(
                    0, AgentSessionHistoryConstants.MESSAGE_TOOL_STEPS_MAX_COUNT));
        }
        return steps;
    }

    /** 用续跑结果回填 interrupt 占位步骤，保留原工具名。 */
    private static List<AgentToolStepSnapshot> mergeResumeToolSteps(
            List<AgentToolStepSnapshot> priorSteps, List<AgentToolStepSnapshot> resumeSteps) {
        List<AgentToolStepSnapshot> prior = priorSteps == null ? List.of() : priorSteps;
        List<AgentToolStepSnapshot> resume = resumeSteps == null ? List.of() : resumeSteps;
        if (prior.isEmpty()) {
            return resume;
        }
        if (resume.isEmpty()) {
            return markToolStepsCompleted(prior);
        }
        List<AgentToolStepSnapshot> out = new ArrayList<>(prior.size());
        int resumeIdx = 0;
        for (AgentToolStepSnapshot p : prior) {
            if (p == null) {
                continue;
            }
            String priorDetail = p.detail() == null ? "" : p.detail();
            if (p.completed() && !priorDetail.isBlank()) {
                out.add(p);
                continue;
            }
            AgentToolStepSnapshot fill = null;
            while (resumeIdx < resume.size()) {
                AgentToolStepSnapshot candidate = resume.get(resumeIdx++);
                if (candidate == null) {
                    continue;
                }
                String detail = candidate.detail() == null ? "" : candidate.detail();
                if (!detail.isBlank() || candidate.completed()) {
                    fill = candidate;
                    break;
                }
            }
            if (fill != null) {
                String detail = fill.detail() == null ? "" : fill.detail();
                if (detail.isBlank()) {
                    detail = priorDetail;
                }
                out.add(new AgentToolStepSnapshot(p.name(), detail, true));
            } else {
                out.add(new AgentToolStepSnapshot(p.name(), priorDetail, true));
            }
        }
        return out;
    }

    // ---- 原仓库逻辑（mapper 化） ----

    /**
     * 插入会话元数据；已存在则不更新（保护用户重命名的 title）。
     * 先查再插：已有会话不能靠 catch 唯一键冲突继续。PostgreSQL 会把当前事务标成 aborted，
     * 后续 {@code UPDATE model_id} 会以 25P02 失败。
     *
     * @return {@code true} 若实际插入了新行
     */
    private boolean insertSessionIfAbsent(
            String tenantId,
            String userId,
            String sessionId,
            String title,
            String preview,
            String scenarioId,
            String source) {
        AgentSessionMeta existing = metaMapper.selectOne(sessionScope(tenantId, userId, sessionId)
                .select(AgentSessionMeta::getSource));
        if (existing != null) {
            String existingSource = existing.getSource() == null
                    ? AgentSessionSource.CONSOLE
                    : existing.getSource();
            if (!source.equals(existingSource)) {
                throw new VastCortexConflictException(
                        "session_id already used by source=" + existingSource);
            }
            return false;
        }
        AgentSessionMeta row = new AgentSessionMeta();
        row.setTenantId(tenantId);
        row.setUserId(userId);
        row.setSessionId(sessionId);
        row.setTitle(nullToEmpty(title));
        row.setPreview(nullToEmpty(preview));
        row.setScenarioId(ValueNormalize.blankToNull(scenarioId));
        row.setSource(source);
        row.setPinned(false);
        metaMapper.insert(row);
        return true;
    }

    private void updatePreviewScenarioAndTimestamp(
            String tenantId,
            String userId,
            String sessionId,
            String preview,
            String scenarioId,
            String sourceOrNull) {
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<AgentSessionMeta> update =
                Wrappers.<AgentSessionMeta>lambdaUpdate()
                        .set(AgentSessionMeta::getPreview, nullToEmpty(preview))
                        .set(AgentSessionMeta::getScenarioId, ValueNormalize.blankToNull(scenarioId))
                        .set(AgentSessionMeta::getUpdatedAt, Instant.now())
                        .eq(AgentSessionMeta::getTenantId, tenantId)
                        .eq(AgentSessionMeta::getUserId, userId)
                        .eq(AgentSessionMeta::getSessionId, sessionId);
        if (sourceOrNull != null) {
            update.eq(AgentSessionMeta::getSource, sourceOrNull);
        }
        metaMapper.update(null, update);
    }

    private void updateSessionModelId(
            String tenantId, String userId, String sessionId, String modelId, String source) {
        // 不修改 updated_at（跟随 default 的语义不受打扰）
        metaMapper.update(null, Wrappers.<AgentSessionMeta>lambdaUpdate()
                .set(AgentSessionMeta::getModelId, ValueNormalize.blankToNull(modelId))
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId)
                .eq(AgentSessionMeta::getSource, source));
    }

    private void insertMessage(
            String tenantId, String userId, String sessionId, String role, String content,
            Integer thinkingMs, List<AgentToolStepSnapshot> toolSteps, String scenarioId,
            String modelId, String finishReason, String errorCode, String errorMessage) {
        AgentSessionMessage row = new AgentSessionMessage();
        row.setTenantId(tenantId);
        row.setUserId(userId);
        row.setSessionId(sessionId);
        row.setRole(role);
        row.setContent(content);
        row.setThinkingMs(thinkingMs);
        row.setToolSteps(toolSteps == null ? List.of() : toolSteps);
        row.setScenarioId(ValueNormalize.blankToNull(scenarioId));
        row.setModelId(ValueNormalize.blankToNull(modelId));
        row.setFinishReason(ValueNormalize.blankToNull(finishReason));
        row.setErrorCode(ValueNormalize.blankToNull(errorCode));
        row.setErrorMessage(ValueNormalize.blankToNull(errorMessage));
        messageMapper.insert(row);
    }

    /**
     * 读消息窗口内：除最新一条外的 ASKING 落库收口，并回写内存行供本次响应使用。
     */
    private void healSupersededAskingInWindow(List<AgentSessionMessage> newestFirst) {
        if (newestFirst == null || newestFirst.size() <= 1) {
            return;
        }
        Long keepId = newestFirst.get(0).getId();
        for (int i = 1; i < newestFirst.size(); i++) {
            AgentSessionMessage row = newestFirst.get(i);
            if (row == null || row.getId() == null) {
                continue;
            }
            if (keepId != null && keepId.equals(row.getId())) {
                continue;
            }
            if (!FinishReason.isAwaitingConfirmWireValue(row.getFinishReason())) {
                continue;
            }
            applyAskingResolved(row);
            newestFirst.set(i, row);
        }
    }

    /**
     * 将会话内 {@code finish_reason=asking} 收口为 {@code done}，并标记未完成工具步骤完成。
     *
     * @param keepMessageId 若非 null，跳过该行（保留仍待确认的末条）；null 表示全部收口
     */
    private void resolveAskingRows(
            String tenantId, String userId, String sessionId, Long keepMessageId) {
        List<AgentSessionMessage> askingRows = messageMapper.selectList(
                Wrappers.<AgentSessionMessage>lambdaQuery()
                        .eq(AgentSessionMessage::getTenantId, tenantId)
                        .eq(AgentSessionMessage::getUserId, userId)
                        .eq(AgentSessionMessage::getSessionId, sessionId)
                        .eq(AgentSessionMessage::getFinishReason, FinishReason.ASKING.wireValue()));
        if (askingRows == null || askingRows.isEmpty()) {
            return;
        }
        for (AgentSessionMessage row : askingRows) {
            if (row == null || row.getId() == null) {
                continue;
            }
            if (keepMessageId != null && keepMessageId.equals(row.getId())) {
                continue;
            }
            applyAskingResolved(row);
        }
    }

    private void applyAskingResolved(AgentSessionMessage row) {
        // 只清确认态；工具占位留给 resume 回填，避免先标完成又丢正文
        row.setFinishReason(FinishReason.DONE.wireValue());
        row.setErrorCode(null);
        row.setErrorMessage(null);
        messageMapper.updateById(row);
        messageMapper.update(
                null,
                Wrappers.<AgentSessionMessage>lambdaUpdate()
                        .set(AgentSessionMessage::getErrorCode, null)
                        .set(AgentSessionMessage::getErrorMessage, null)
                        .eq(AgentSessionMessage::getId, row.getId())
                        .eq(AgentSessionMessage::getTenantId, row.getTenantId())
                        .eq(AgentSessionMessage::getUserId, row.getUserId())
                        .eq(AgentSessionMessage::getSessionId, row.getSessionId()));
    }

    private static List<AgentToolStepSnapshot> markToolStepsCompleted(
            List<AgentToolStepSnapshot> steps) {
        if (steps == null || steps.isEmpty()) {
            return List.of();
        }
        List<AgentToolStepSnapshot> out = new ArrayList<>(steps.size());
        for (AgentToolStepSnapshot step : steps) {
            if (step == null) {
                continue;
            }
            if (step.completed()) {
                out.add(step);
            } else {
                String detail = step.detail() == null ? "" : step.detail();
                out.add(new AgentToolStepSnapshot(step.name(), detail, true));
            }
        }
        return out;
    }

    private int countPinned(String tenantId, String userId) {
        Long count = metaMapper.selectCount(Wrappers.<AgentSessionMeta>lambdaQuery()
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::isPinned, true));
        return count == null ? 0 : count.intValue();
    }

    private int countSessions(String tenantId, String userId, String source) {
        Long count = metaMapper.selectCount(Wrappers.<AgentSessionMeta>lambdaQuery()
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSource, source));
        return count == null ? 0 : count.intValue();
    }

    /** 保留最近 keepCount 条消息，删除更旧的。不足 keepCount 时一行都不删。两步法（双库通吃，语义同旧 PG 单条 SQL）。 */
    private int trimMessagesBeyond(String tenantId, String userId, String sessionId, int keepCount) {
        if (keepCount <= 0) {
            return 0;
        }
        List<AgentSessionMessage> idsDesc = messageMapper.selectList(
                Wrappers.<AgentSessionMessage>lambdaQuery()
                        .select(AgentSessionMessage::getId)
                        .eq(AgentSessionMessage::getTenantId, tenantId)
                        .eq(AgentSessionMessage::getUserId, userId)
                        .eq(AgentSessionMessage::getSessionId, sessionId)
                        .orderByDesc(AgentSessionMessage::getId));
        if (idsDesc.size() <= keepCount) {
            return 0;
        }
        long threshold = idsDesc.get(keepCount - 1).getId();
        return messageMapper.delete(Wrappers.<AgentSessionMessage>lambdaQuery()
                .eq(AgentSessionMessage::getTenantId, tenantId)
                .eq(AgentSessionMessage::getUserId, userId)
                .eq(AgentSessionMessage::getSessionId, sessionId)
                .lt(AgentSessionMessage::getId, threshold));
    }

    /**
     * 按 AgentState slot 删除 {@code vc_sessions} 行（AgentScope 自管表，spec 约定保留 JdbcTemplate）。
     * {@code slotId} MUST 来自 {@link RuntimeContextAssembler#composeAgentStateSlotId}，
     * 与 {@code PostgresAgentStateStore.slotId} 同形。
     */
    private void deleteAgentStateBySlotId(String slotId) {
        agentStateJdbc.update(
                "DELETE FROM " + qualifiedAgentStateTable() + " WHERE session_id = ?",
                slotId);
    }

    /** 淘汰最旧的非置顶会话（限定 source），返回被删会话的 client sessionId 列表。 */
    private List<String> deleteOldestUnpinnedSessions(
            String tenantId, String userId, String source, int count) {
        if (count <= 0) {
            return List.of();
        }
        List<AgentSessionMeta> oldest = metaMapper.selectList(Wrappers.<AgentSessionMeta>lambdaQuery()
                .select(AgentSessionMeta::getSessionId)
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSource, source)
                .eq(AgentSessionMeta::isPinned, false)
                .orderByAsc(AgentSessionMeta::getUpdatedAt)
                .last(SQL_LIMIT + count));
        List<String> ids = new ArrayList<>(oldest.size());
        for (AgentSessionMeta row : oldest) {
            ids.add(row.getSessionId());
            metaMapper.delete(sessionScope(tenantId, userId, row.getSessionId())
                    .eq(AgentSessionMeta::getSource, source));
        }
        return ids;
    }

    private String qualifiedAgentStateTable() {
        return agentProperties.getSchemaName() + "." + agentProperties.getSessionTableName();
    }

    private AgentSessionMeta selectSession(
            String tenantId, String userId, String sessionId,
            com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AgentSessionMeta> wrapper) {
        return metaMapper.selectOne(wrapper
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId));
    }

    private AgentSessionMeta selectSessionBySource(
            String tenantId,
            String userId,
            String sessionId,
            String source,
            com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AgentSessionMeta> wrapper) {
        return metaMapper.selectOne(wrapper
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId)
                .eq(AgentSessionMeta::getSource, source));
    }

    private AgentSessionMeta selectConsoleSession(
            String tenantId, String userId, String sessionId,
            com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AgentSessionMeta> wrapper) {
        return selectSessionBySource(
                tenantId, userId, sessionId, AgentSessionSource.CONSOLE, wrapper);
    }

    private boolean existsConsoleSession(String tenantId, String userId, String sessionId) {
        return metaMapper.selectCount(consoleSessionScope(tenantId, userId, sessionId)) > 0;
    }

    private static com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AgentSessionMeta> sessionScope(
            String tenantId, String userId, String sessionId) {
        return Wrappers.<AgentSessionMeta>lambdaQuery()
                .eq(AgentSessionMeta::getTenantId, tenantId)
                .eq(AgentSessionMeta::getUserId, userId)
                .eq(AgentSessionMeta::getSessionId, sessionId);
    }

    private static com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AgentSessionMeta> consoleSessionScope(
            String tenantId, String userId, String sessionId) {
        return sessionScope(tenantId, userId, sessionId)
                .eq(AgentSessionMeta::getSource, AgentSessionSource.CONSOLE);
    }

    private void evictSessionsIfNeeded(String tenantId, String userId, String source) {
        int max = sessionHistory.getRetentionMaxPerUser();
        if (max <= 0) {
            return;
        }
        int count = countSessions(tenantId, userId, source);
        if (count <= max) {
            return;
        }
        int toDelete = count - max;
        List<String> deleted = deleteOldestUnpinnedSessions(tenantId, userId, source, toDelete);
        for (String sid : deleted) {
            String slotId = assembler.composeAgentStateSlotId(tenantId, userId, sid);
            deleteAgentStateBySlotId(slotId);
        }
        if (!deleted.isEmpty()) {
            log.info(
                    "agent session retention trimmed tenantId={} userId={} source={} deleted={}",
                    tenantId,
                    userId,
                    source,
                    deleted.size());
        }
    }

    private static String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.length() <= maxChars) {
            return trimmed;
        }
        return trimmed.substring(0, maxChars) + "…";
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
