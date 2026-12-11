package cn.com.vastbase.vastcortex.agent.definition;

/**
 * 编排知识范围 / 远程检索工具可调常量。
 */
public final class AgentKnowledgeConstants {

    /** 共享 Toolkit 上远程检索工具组名（非 Skill 组）。 */
    public static final String REMOTE_KNOWLEDGE_GROUP = "remote_knowledge";

    /** 通用远程检索工具名。 */
    public static final String SEARCH_REMOTE_KNOWLEDGE_TOOL = "search_remote_knowledge";

    /** 远程检索工具输出总长度上限（字符）。 */
    public static final int REMOTE_SEARCH_OUTPUT_MAX_CHARS = 12_000;

    /**
     * 系统提示中知识库检索段落模板。
     * 占位：{@code {localTools}}、{@code {remoteDatasets}}。
     */
    public static final String KNOWLEDGE_GUIDE_TEMPLATE =
            """
            ## 知识库检索

            本会话可检索以下知识范围。涉及这些问题时先调用对应工具再作答；无命中或知识库不可用时请明确说明，再视情况结合通用知识。
            调用 `search_remote_knowledge` 时必须传入 `dataset`（展示名或 id），禁止省略后全库检索。

            ### 本地场景库
            %s

            ### 外部知识库
            %s
            """;

    private AgentKnowledgeConstants() {
    }
}
