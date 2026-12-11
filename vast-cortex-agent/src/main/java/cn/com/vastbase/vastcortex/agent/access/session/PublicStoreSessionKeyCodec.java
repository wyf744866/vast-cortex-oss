package cn.com.vastbase.vastcortex.agent.access.session;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.springframework.stereotype.Component;

/**
 * 对外协议客户端会话 id ↔ 存储会话键（{@code tenant__clientId}）编解码。
 * <p>
 * AG-UI 处理器会用 {@code threadId} 覆盖 {@code RuntimeContext.sessionId}，
 * Agent Protocol 任务仓按 {@code task_id} 寻址；入站须改写为存储键，出站再还原。
 * 业务表 {@code vc_agent_session.session_id} 仍存客户端 id。
 * <p>
 * 命名避开 {@code Mapper}，以免与 MyBatis 持久化层混淆。
 */
@Component
public class PublicStoreSessionKeyCodec {

    private static final int STORE_SESSION_ID_MAX_LENGTH = 255;

    /**
     * 客户端 id → 存储键 {@code tenant__clientId}。
     */
    public String toStoreSessionId(String tenantId, String clientSessionId) {
        String tenant = requireNonBlank("tenantId", tenantId);
        String client = requireNonBlank("clientSessionId", clientSessionId);
        if (client.length() > PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "client session id exceeds "
                            + PublicAgentConstants.CLIENT_SESSION_ID_MAX_LENGTH
                            + " characters");
        }
        rejectSeparator("tenantId", tenant);
        rejectSeparator("clientSessionId", client);
        PublicAgentConstants.requireSafeClientSessionId("clientSessionId", client);
        String storeId = tenant + RuntimeContextAssembler.SESSION_KEY_SEPARATOR + client;
        if (storeId.length() > STORE_SESSION_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "composed session key exceeds " + STORE_SESSION_ID_MAX_LENGTH + " characters");
        }
        return storeId;
    }

    /**
     * 存储键 → 客户端 id；前缀须匹配当前租户。
     */
    public String toClientSessionId(String tenantId, String storeSessionId) {
        String tenant = requireNonBlank("tenantId", tenantId);
        String store = requireNonBlank("storeSessionId", storeSessionId);
        String prefix = tenant + RuntimeContextAssembler.SESSION_KEY_SEPARATOR;
        if (!store.startsWith(prefix)) {
            throw new VastCortexBadRequestException("store session id does not match tenant");
        }
        String client = store.substring(prefix.length());
        if (client.isBlank()) {
            throw new VastCortexBadRequestException("client session id is blank");
        }
        return client;
    }

    private static String requireNonBlank(String field, String value) {
        if (value == null || value.isBlank()) {
            throw new VastCortexBadRequestException(field + " is required");
        }
        return value.trim();
    }

    private static void rejectSeparator(String field, String value) {
        if (value.contains(RuntimeContextAssembler.SESSION_KEY_SEPARATOR)) {
            throw new VastCortexBadRequestException(
                    field + " must not contain separator '"
                            + RuntimeContextAssembler.SESSION_KEY_SEPARATOR + "'");
        }
    }
}
