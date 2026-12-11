package cn.com.vastbase.vastcortex.agent.tool.corpus;

/**
 * Agent 知识检索工具可调参数（类常量，便于后续 {@code @Value} 配置化）。
 */
public final class CorpusToolConstants {

    /** 语料库级 tool group 前缀：{@code knowledge_{corpusKey}}。 */
    public static final String CORPUS_GROUP_PREFIX = "knowledge_";

    /** Skill 级知识 tool group 前缀：{@code skill_knowledge_{skillName}}。 */
    public static final String SKILL_KNOWLEDGE_GROUP_PREFIX = "skill_knowledge_";

    /** 工具返回文本截断上限（字符）。 */
    public static final int KNOWLEDGE_TOOL_RESULT_MAX_CHARS = 8000;

    private CorpusToolConstants() {
    }

    public static String corpusGroupName(String corpusKey) {
        return CORPUS_GROUP_PREFIX + corpusKey;
    }

    public static String skillKnowledgeGroupName(String skillName) {
        return SKILL_KNOWLEDGE_GROUP_PREFIX + skillName;
    }

    public static String toolNameForCorpus(String corpusKey) {
        return "search_" + corpusKey;
    }
}
