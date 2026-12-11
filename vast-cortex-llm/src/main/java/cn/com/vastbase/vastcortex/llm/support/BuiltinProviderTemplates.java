package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.llm.model.BuiltinProviderTemplate;
import cn.com.vastbase.vastcortex.llm.model.ChatDialect;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 代码侧内置供应商模板清单。仅含 AgentScope 已提供 Formatter 且已走通的厂商。
 * <p>
 * 从清单移除模板时：从 {@link #all()} 删掉，并加入 {@link #retiredTemplateIds()}，
 * 启动同步才级联删除对应库行（避免回滚旧 jar / 手改 template_id 误删）。
 */
public final class BuiltinProviderTemplates {

    private static final Map<String, BuiltinProviderTemplate> BY_ID = new LinkedHashMap<>();

    /**
     * 已从现网清单退役、须删库行的模板 ID。当前无退役项。
     * 缩清单发版时：移出 {@link #all()} 的同时写入此处。
     */
    private static final Set<String> RETIRED_TEMPLATE_IDS = Set.of();

    static {
        register(BuiltinProviderTemplate.of(
                ChatDialect.DEEPSEEK, "DeepSeek", "https://api.deepseek.com"));
        register(BuiltinProviderTemplate.of(
                ChatDialect.GLM, "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4"));
        register(BuiltinProviderTemplate.of(
                ChatDialect.KIMI, "Kimi", "https://api.moonshot.cn/v1"));
        register(BuiltinProviderTemplate.of(
                ChatDialect.MINIMAX, "MiniMax", "https://api.minimaxi.com/v1"));
    }

    private BuiltinProviderTemplates() {
    }

    private static void register(BuiltinProviderTemplate template) {
        BY_ID.put(template.getTemplateId(), template);
    }

    public static List<BuiltinProviderTemplate> all() {
        return List.copyOf(BY_ID.values());
    }

    public static Collection<String> templateIds() {
        return BY_ID.keySet();
    }

    /** 发版缩清单后须删库的模板 ID；未列入则启动期不级联删除。 */
    public static Set<String> retiredTemplateIds() {
        return RETIRED_TEMPLATE_IDS;
    }

    /**
     * 模板 ID 归一：空白 → empty；否则 trim + lower-case（与 {@link ChatDialect#normalize} 一致，
     * 但不把空白映射成 openai）。
     */
    public static Optional<String> normalizeId(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(templateId.trim().toLowerCase());
    }

    public static Optional<BuiltinProviderTemplate> find(String templateId) {
        return normalizeId(templateId).map(BY_ID::get);
    }

    /**
     * 由模板 ID 解析有效方言；无模板或未登记 → {@link ChatDialect#OPENAI}。
     */
    public static String resolveDialect(String templateId) {
        return find(templateId)
                .map(BuiltinProviderTemplate::getChatDialect)
                .orElse(ChatDialect.OPENAI);
    }
}
