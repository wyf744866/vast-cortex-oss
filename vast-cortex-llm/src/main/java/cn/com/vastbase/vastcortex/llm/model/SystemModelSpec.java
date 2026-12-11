package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.ArrayList;
import java.util.List;

/**
 * 一条系统模型别名的完整指定，构造时即校验完毕。
 *
 * <p>保留别名的 {@code kind} 与 {@code requiresVision} 由 {@link SystemModelAliases} 兜底，
 * 请求里带什么都不作数；自定义别名只允许 {@link SystemModelKind#CHAT}。
 */
public final class SystemModelSpec {

    private final String alias;
    private final SystemModelKind kind;
    private final boolean requiresVision;
    private final String description;
    private final String modelId;
    private final List<String> fallbacks;

    private SystemModelSpec(String alias,
                            SystemModelKind kind,
                            boolean requiresVision,
                            String description,
                            String modelId,
                            List<String> fallbacks) {
        this.alias = alias;
        this.kind = kind;
        this.requiresVision = requiresVision;
        this.description = description;
        this.modelId = modelId;
        this.fallbacks = fallbacks;
    }

    public static SystemModelSpec of(String rawAlias,
                                     SystemModelKind requestedKind,
                                     Boolean requestedRequiresVision,
                                     String rawDescription,
                                     String rawModelId,
                                     List<String> rawFallbacks) {
        String alias = SystemModelAliases.normalize(rawAlias);
        String modelId = (rawModelId == null || rawModelId.isBlank()) ? null : rawModelId.trim();
        SystemModelAliases.Reserved reserved = SystemModelAliases.find(alias);

        SystemModelKind kind;
        boolean requiresVision;
        String description = trimDescription(rawDescription);
        if (reserved != null) {
            kind = reserved.getKind();
            requiresVision = reserved.isRequiresVision();
            // description 为 null 表示请求未传，由 Service 在更新时保留库内值；新建时再回填保留描述
        } else {
            kind = requestedKind == null ? SystemModelKind.CHAT : requestedKind;
            if (kind.isInferenceEndpoint()) {
                throw new VastCortexBadRequestException(
                        "kind " + kind.value() + " only accepts the reserved alias " + kind.value());
            }
            requiresVision = requestedRequiresVision != null && requestedRequiresVision.booleanValue();
        }

        return new SystemModelSpec(alias, kind, requiresVision, description, modelId, cleanFallbacks(kind, rawFallbacks, modelId));
    }

    private static String trimDescription(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > SystemModelAliases.DESCRIPTION_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "description must be at most " + SystemModelAliases.DESCRIPTION_MAX_LENGTH + " characters");
        }
        return trimmed;
    }

    /** 备选只在网关内生效，因此只有对话别名保留 fallbacks。 */
    private static List<String> cleanFallbacks(SystemModelKind kind, List<String> raw, String modelId) {
        List<String> cleaned = new ArrayList<>();
        if (raw == null || kind != SystemModelKind.CHAT) {
            return cleaned;
        }
        for (String fallbackId : raw) {
            if (fallbackId == null || fallbackId.isBlank()) {
                continue;
            }
            if (fallbackId.equals(modelId) || cleaned.contains(fallbackId)) {
                continue;
            }
            cleaned.add(fallbackId);
        }
        return cleaned;
    }

    public String getAlias() {
        return alias;
    }

    public SystemModelKind getKind() {
        return kind;
    }

    public boolean isRequiresVision() {
        return requiresVision;
    }

    public String getDescription() {
        return description;
    }

    public String getModelId() {
        return modelId;
    }

    /** 别名可以先建出来、稍后再指定模型，因此 modelId 允许为空。 */
    public boolean hasModel() {
        return modelId != null;
    }

    public List<String> getFallbacks() {
        return fallbacks;
    }
}
