package cn.com.vastbase.vastcortex.agent.context;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.RuntimeContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 组装多用户 {@link RuntimeContext}。{@code userId}/{@code sessionId} 必填；{@code tenantId} 可站点缺省。
 */
@Component
public class RuntimeContextAssembler {

    public static final String EXTRA_TENANT_ID = "tenantId";
    public static final String EXTRA_CLIENT_SESSION_ID = "clientSessionId";
    /**
     * 隔离键分隔符。选用跨平台文件名可用字符，以兼容 Windows：AgentScope
     * {@code WorkspaceManager} 会把 {@code RuntimeContext.sessionId} 原样拼进工作区路径，
     * {@code :} 在 Windows 上会触发 {@code InvalidPathException}。
     */
    public static final String SESSION_KEY_SEPARATOR = "__";

    /**
     * AgentScope {@code PostgresAgentStateStore.slotId} 中 {@code userId} 与
     * {@code RuntimeContext.sessionId} 的分隔符（库表 {@code vc_sessions.session_id} 存的是整段 slot）。
     */
    public static final String AGENT_STATE_SLOT_SEPARATOR = ":";

    private static final int STORE_SESSION_ID_MAX_LENGTH = 255;

    private final AgentProperties properties;
    private final KnowledgeContextResolver knowledgeContextResolver;

    public RuntimeContextAssembler(
            AgentProperties properties,
            KnowledgeContextResolver knowledgeContextResolver) {
        this.properties = properties;
        this.knowledgeContextResolver = knowledgeContextResolver;
    }

    public RuntimeContext assemble(String tenantId, String userId, String sessionId) {
        return assemble(tenantId, userId, sessionId, Map.of(), ChatModelSelection.SYSTEM_DEFAULT);
    }

    public RuntimeContext assemble(
            String tenantId,
            String userId,
            String sessionId,
            Map<String, String> requestHeaders,
            ChatModelSelection selection) {
        SessionIdentity identity = requireIdentity(tenantId, userId, sessionId);
        String storeSessionId = composeFromIdentity(identity);
        Map<String, String> headers = requestHeaders == null ? Map.of() : requestHeaders;
        KnowledgeCallContext knowledgeContext = knowledgeContextResolver.resolve(headers);
        ChatModelSelection safeSelection =
                selection == null ? ChatModelSelection.SYSTEM_DEFAULT : selection;
        return RuntimeContext.builder()
                .userId(identity.user())
                .sessionId(storeSessionId)
                .put(EXTRA_TENANT_ID, identity.tenant())
                .put(EXTRA_CLIENT_SESSION_ID, identity.clientSessionId())
                .put(KnowledgeCallContext.class, knowledgeContext)
                .put(ChatModelSelection.class, safeSelection)
                .build();
    }

    /**
     * 组装 {@code vc_sessions.session_id} 列值，对齐
     * {@code PostgresAgentStateStore.slotId(userId, runtimeSessionId)}：
     * {@code userId + ":" + (tenant + "__" + clientSessionId)}。
     * 删除会话与保留量淘汰清理 AgentState 时 MUST 复用本方法；
     * {@link RuntimeContext#getSessionId()} 仅含冒号后半段，不得拿来直接当库表键删。
     */
    public String composeAgentStateSlotId(String tenantId, String userId, String clientSessionId) {
        SessionIdentity identity = requireIdentity(tenantId, userId, clientSessionId);
        String storeSessionId = composeFromIdentity(identity);
        return identity.user() + AGENT_STATE_SLOT_SEPARATOR + storeSessionId;
    }

    /**
     * 校验并归一化身份：userId/sessionId 必填；tenantId 空则回落站点缺省。
     */
    private SessionIdentity requireIdentity(String tenantId, String userId, String clientSessionId) {
        if (userId == null || userId.isBlank()) {
            throw new VastCortexBadRequestException("userId is required");
        }
        if (clientSessionId == null || clientSessionId.isBlank()) {
            throw new VastCortexBadRequestException("sessionId is required");
        }
        String tenant = tenantId;
        if (tenant == null || tenant.isBlank()) {
            tenant = properties.getDefaultTenantId();
        }
        return new SessionIdentity(tenant.trim(), userId.trim(), clientSessionId.trim());
    }

    private static String composeFromIdentity(SessionIdentity identity) {
        rejectSeparator(EXTRA_TENANT_ID, identity.tenant());
        rejectSeparator("userId", identity.user());
        rejectSeparator("sessionId", identity.clientSessionId());
        String storeSessionId = identity.tenant() + SESSION_KEY_SEPARATOR + identity.clientSessionId();
        if (storeSessionId.length() > STORE_SESSION_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "composed session key exceeds " + STORE_SESSION_ID_MAX_LENGTH + " characters");
        }
        return storeSessionId;
    }

    private static void rejectSeparator(String field, String value) {
        if (value.contains(SESSION_KEY_SEPARATOR)) {
            throw new VastCortexBadRequestException(
                    field + " must not contain separator '" + SESSION_KEY_SEPARATOR + "'");
        }
    }

    private record SessionIdentity(String tenant, String user, String clientSessionId) {
    }

    public String tenantIdOf(RuntimeContext ctx) {
        if (ctx == null) {
            return properties.getDefaultTenantId();
        }
        Object v = ctx.get(EXTRA_TENANT_ID);
        if (v == null) {
            return properties.getDefaultTenantId();
        }
        String s = v.toString();
        if (s.isBlank()) {
            return properties.getDefaultTenantId();
        }
        return s;
    }
}
