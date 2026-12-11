package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.regex.Pattern;

/**
 * Agent 定义创建/更新载荷（领域侧，非 HTTP DTO）。
 * <p>
 * create：{@code agentId}/{@code name} 必填；{@code enabled} 缺省视为 true；
 * {@code config} 缺省用 {@link AgentDefinitionConfig#defaults()}。
 * <p>
 * update：{@code agentId} 定位行；其余字段为 null 表示保留原值；
 * {@code config} 非 null 时整份替换。
 */
public final class AgentDefinitionSpec {

    private static final Pattern AGENT_ID_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private final String agentId;
    private final String name;
    private final String description;
    private final Boolean enabled;
    private final AgentDefinitionConfig config;

    private AgentDefinitionSpec(
            String agentId,
            String name,
            String description,
            Boolean enabled,
            AgentDefinitionConfig config) {
        this.agentId = agentId;
        this.name = name;
        this.description = description;
        this.enabled = enabled;
        this.config = config;
    }

    public static AgentDefinitionSpec of(
            String agentId,
            String name,
            String description,
            Boolean enabled,
            AgentDefinitionConfig config) {
        return new AgentDefinitionSpec(agentId, name, description, enabled, config);
    }

    /**
     * 创建前规范化：校验并修剪 agentId/name/description，补齐 enabled/config 缺省。
     */
    public AgentDefinitionSpec forCreate() {
        String id = requireValidAgentId(agentId);
        String trimmedName = requireName(name);
        String trimmedDescription = normalizeDescription(description);
        Boolean enabledFlag = enabled == null || enabled;
        AgentDefinitionConfig safeConfig =
                config == null ? AgentDefinitionConfig.defaults() : config;
        safeConfig.requireWithinLimits();
        return new AgentDefinitionSpec(
                id, trimmedName, trimmedDescription, enabledFlag, safeConfig);
    }

    /**
     * 更新前规范化：校验 agentId；出现的 name/description 做修剪与长度校验。
     * 省略字段保持 null；description 显式传空串时规范为 {@code ""}（表示清空）。
     * 若带 config 则先做长度校验。
     */
    public AgentDefinitionSpec forUpdate() {
        String id = normalizeAgentId(agentId);
        String nextName = name == null ? null : requireName(name);
        String nextDescription = null;
        if (description != null) {
            String normalized = normalizeDescription(description);
            // null 表示省略；"" 表示清空，避免与省略混淆
            nextDescription = normalized == null ? "" : normalized;
        }
        if (config != null) {
            config.requireWithinLimits();
        }
        return new AgentDefinitionSpec(id, nextName, nextDescription, enabled, config);
    }

    /** 查询用：非空并 trim。 */
    public static String normalizeAgentId(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            throw new VastCortexBadRequestException("agent_id is required");
        }
        return agentId.trim();
    }

    public String agentId() {
        return agentId;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public Boolean enabled() {
        return enabled;
    }

    public AgentDefinitionConfig config() {
        return config;
    }

    private static String requireValidAgentId(String agentId) {
        String id = normalizeAgentId(agentId);
        if (id.length() < AgentDefinitionConstants.AGENT_ID_MIN_LENGTH
                || id.length() > AgentDefinitionConstants.AGENT_ID_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "agent_id length must be "
                            + AgentDefinitionConstants.AGENT_ID_MIN_LENGTH
                            + "-"
                            + AgentDefinitionConstants.AGENT_ID_MAX_LENGTH);
        }
        if (!AGENT_ID_PATTERN.matcher(id).matches()) {
            throw new VastCortexBadRequestException(
                    "agent_id must be lowercase letters, digits and hyphens");
        }
        if (AgentDefinitionConstants.PROBE_AGENT_ID.equals(id)) {
            throw new VastCortexBadRequestException(
                    "agent_id is reserved: " + AgentDefinitionConstants.PROBE_AGENT_ID);
        }
        return id;
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new VastCortexBadRequestException("name is required");
        }
        String trimmed = name.trim();
        if (trimmed.length() > AgentDefinitionConstants.AGENT_NAME_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "name exceeds " + AgentDefinitionConstants.AGENT_NAME_MAX_LENGTH + " characters");
        }
        return trimmed;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > AgentDefinitionConstants.AGENT_DESCRIPTION_MAX_CHARS) {
            throw new VastCortexBadRequestException(
                    "description exceeds "
                            + AgentDefinitionConstants.AGENT_DESCRIPTION_MAX_CHARS
                            + " characters");
        }
        return trimmed;
    }
}
