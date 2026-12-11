package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 系统模型别名的命名规则与保留别名。
 *
 * <p>对话别名由实施自定义（例如 {@code fast}、{@code reasoning}），使用方只认这些名字。
 * 下面五个是保留别名：类别与能力要求由本类兜底，实施改不了，避免把纯文本模型指到 {@code vision}
 * 之类的配置事故。
 */
public final class SystemModelAliases {

    /** 文本对话与 SQL 改写使用的默认别名。SQL 改写与进程内对话槽都读它。 */
    public static final String DEFAULT = "default";
    /** 看图对话。只接受标记可看图的 chat 模型。 */
    public static final String VISION = "vision";
    public static final String EMBEDDING = "embedding";
    public static final String RERANK = "rerank";
    public static final String OCR = "ocr";

    public static final int ALIAS_MAX_LENGTH = 32;
    public static final int DESCRIPTION_MAX_LENGTH = 128;

    private static final Pattern ALIAS_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*$");

    private static final Map<String, Reserved> RESERVED = reservedDefinitions();

    private SystemModelAliases() {
    }

    /**
     * 校验并归一化别名。厂商模型名（含大写、点、斜杠等）在这一步就被挡住。
     */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new VastCortexBadRequestException("model alias is required");
        }
        String normalized = raw.trim();
        if (normalized.length() > ALIAS_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "model alias must be at most " + ALIAS_MAX_LENGTH + " characters: " + raw);
        }
        if (!ALIAS_PATTERN.matcher(normalized).matches()) {
            throw new VastCortexBadRequestException(
                    "model alias must match " + ALIAS_PATTERN.pattern() + ": " + raw);
        }
        return normalized;
    }

    public static boolean isReserved(String alias) {
        return RESERVED.containsKey(alias);
    }

    /**
     * 取保留别名定义，不是保留别名则返回 {@code null}。
     */
    public static Reserved find(String alias) {
        return RESERVED.get(alias);
    }

    /**
     * 按控制台展示顺序返回全部保留别名。未配置的保留别名也要在控制台占位，
     * 否则实施看不到「这里可以指定一条」。
     */
    public static List<Reserved> all() {
        return new ArrayList<>(RESERVED.values());
    }

    private static Map<String, Reserved> reservedDefinitions() {
        Map<String, Reserved> map = new LinkedHashMap<>();
        put(map, new Reserved(DEFAULT, SystemModelKind.CHAT, false, "默认对话模型。未指定则对话不可用"));
        put(map, new Reserved(VISION, SystemModelKind.CHAT, true, "看图对话。只能指定可看图的模型"));
        put(map, new Reserved(EMBEDDING, SystemModelKind.EMBEDDING, false, "Embedding 连接，交回使用方自己调用"));
        put(map, new Reserved(RERANK, SystemModelKind.RERANK, false, "Rerank 连接，交回使用方自己调用"));
        put(map, new Reserved(OCR, SystemModelKind.OCR, false, "OCR 连接，交回使用方自己调用"));
        return map;
    }

    private static void put(Map<String, Reserved> map, Reserved reserved) {
        map.put(reserved.getAlias(), reserved);
    }

    /**
     * 保留别名的固定语义。
     */
    public static final class Reserved {

        private final String alias;
        private final SystemModelKind kind;
        private final boolean requiresVision;
        private final String description;

        private Reserved(String alias, SystemModelKind kind, boolean requiresVision, String description) {
            this.alias = alias;
            this.kind = kind;
            this.requiresVision = requiresVision;
            this.description = description;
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
    }
}
