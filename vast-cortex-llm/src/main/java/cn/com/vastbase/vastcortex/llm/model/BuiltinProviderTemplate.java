package cn.com.vastbase.vastcortex.llm.model;

/**
 * 内置供应商模板：稳定模板 ID、展示名、推荐 baseUrl、有效 chat 方言。
 */
public final class BuiltinProviderTemplate {

    private final String templateId;
    private final String displayName;
    private final String recommendedBaseUrl;
    private final String chatDialect;

    public BuiltinProviderTemplate(String templateId,
                                   String displayName,
                                   String recommendedBaseUrl,
                                   String chatDialect) {
        this.templateId = templateId;
        this.displayName = displayName;
        this.recommendedBaseUrl = recommendedBaseUrl;
        this.chatDialect = chatDialect;
    }

    /** 内置模板 ID 与有效方言同值时的便捷构造。 */
    public static BuiltinProviderTemplate of(String templateId,
                                             String displayName,
                                             String recommendedBaseUrl) {
        return new BuiltinProviderTemplate(templateId, displayName, recommendedBaseUrl, templateId);
    }

    public String getTemplateId() {
        return templateId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRecommendedBaseUrl() {
        return recommendedBaseUrl;
    }

    public String getChatDialect() {
        return chatDialect;
    }
}
