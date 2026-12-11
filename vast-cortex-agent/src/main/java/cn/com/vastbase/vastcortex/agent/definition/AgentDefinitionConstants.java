package cn.com.vastbase.vastcortex.agent.definition;

/**
 * Agent 定义与快照可调常量（便于后续转配置）。
 */
public final class AgentDefinitionConstants {

    /** Harness / 定义缺省共用的基础系统提示词。 */
    public static final String DEFAULT_SYS_PROMPT =
            "You are VastCortex, an on-prem database AI runtime.";

    /** 单个 Agent / 会话可勾选的 MCP 数量上限。 */
    public static final int MCPS_MAX_ITEMS = 32;

    /** 单个编排定义可勾选的内置工具数量上限。 */
    public static final int BUILTINS_MAX_ITEMS = 32;

    /** 单个编排定义可勾选的本地语料库数量上限。 */
    public static final int KNOWLEDGES_LOCAL_MAX_ITEMS = 32;

    /**
     * 写入校验时，对单个 remote 连接分页拉取数据集的最大页数；
     * 超过则拒绝保存（页大小取 {@code DATASET_PAGE_SIZE_MAX}）。
     */
    public static final int KNOWLEDGE_VALIDATE_MAX_PAGES = 50;

    public static final int AGENT_ID_MIN_LENGTH = 2;
    public static final int AGENT_ID_MAX_LENGTH = 64;
    public static final int AGENT_NAME_MAX_LENGTH = 128;
    public static final int AGENT_DESCRIPTION_MAX_CHARS = 2000;
    public static final int SYSTEM_PROMPT_MAX_CHARS = 20_000;

    /** AgentPromptMiddleware 须大于 Harness 内置 middleware 默认 order(1)。 */
    public static final int AGENT_PROMPT_MIDDLEWARE_ORDER = 100;
    public static final int AGENT_TOOL_SCOPE_MIDDLEWARE_ORDER = 90;

    /**
     * 测一测与编排 Agent 工作区的共同父目录：
     * {@code {workspaceRoot}/agents/{id}}。测一测用 {@link #PROBE_AGENT_ID}，编排用 {@code agent_id}。
     */
    public static final String WORKSPACE_AGENTS_DIR = "agents";

    /**
     * 测一测壳的工作区目录名，与编排 {@code agent_id} 同级。
     * 同时是测一测 Harness 的 agent name。编排定义不得占用这个 id。
     */
    public static final String PROBE_AGENT_ID = "vast-cortex";

    /** 空库首次启动写入的默认可编辑编排助手。 */
    public static final String DEFAULT_ASSISTANT_AGENT_ID = "default-assistant";
    public static final String DEFAULT_ASSISTANT_NAME = "智能助手";
    public static final String DEFAULT_ASSISTANT_DESCRIPTION =
            "基础对话助手：跟系统默认模型，绑定只读内置工具与全部 Skill，可在配置中按需调整。";

    /** 系统种子写入时的 created_by / updated_by。 */
    public static final String SYSTEM_ACTOR = "system";

    /** 编排壳 runtime：单轮最大 ReAct 步数。 */
    public static final int RUNTIME_MAX_ITERS_DEFAULT = 10;
    public static final int RUNTIME_MAX_ITERS_MIN = 1;
    public static final int RUNTIME_MAX_ITERS_MAX = 500;

    /**
     * 编排壳 runtime：模型失败重试次数（建壳映射为 AgentScope {@code maxRetries = count + 1}）。
     */
    public static final int RUNTIME_MODEL_RETRY_COUNT_DEFAULT = 2;
    public static final int RUNTIME_MODEL_RETRY_COUNT_MIN = 0;
    public static final int RUNTIME_MODEL_RETRY_COUNT_MAX = 9;

    public static final boolean RUNTIME_COMPACTION_ENABLED_DEFAULT = true;
    /** 0 = AgentScope 动态模式（跟随模型上下文窗口；未知时框架退到 160000）。 */
    public static final int RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT = 0;
    public static final int RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN = 0;
    /** 非 0 时的静态阈值下限；`1..999` 拒绝。 */
    public static final int RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN = 1_000;
    public static final int RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX = 2_000_000;
    public static final int RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT = 50;
    public static final int RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN = 0;
    public static final int RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX = 2_000;
    public static final int RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT = 20;
    public static final int RUNTIME_COMPACTION_KEEP_MESSAGES_MIN = 1;
    public static final int RUNTIME_COMPACTION_KEEP_MESSAGES_MAX = 200;

    public static final boolean RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT = true;
    public static final int RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT = 80_000;
    public static final int RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN = 5_000;
    public static final int RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX = 1_000_000;

    /** 同一 {@code (agentId, surface)} 下保留的历史建壳规格壳上限。 */
    public static final int RUNTIME_SHELLS_PER_SURFACE_MAX = 4;

    private AgentDefinitionConstants() {
    }
}
