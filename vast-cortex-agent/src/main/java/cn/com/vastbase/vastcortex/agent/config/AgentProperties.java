package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.session.history.AgentSessionHistoryConstants;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * AgentScope 宿主配置。身份头名、缺省租户、工作区与技能表名提成可配项。
 */
@ConfigurationProperties(prefix = "vast-cortex.agent")
public class AgentProperties {

    public static final String DEFAULT_USER_ID_HEADER = "X-User-Id";
    public static final String DEFAULT_SESSION_ID_HEADER = "X-Session-Id";
    public static final String DEFAULT_TENANT_ID_HEADER = "X-Tenant-Id";
    public static final String DEFAULT_TENANT_ID = "default";
    public static final String DEFAULT_TARGET_DB_VERSION_HEADER = "X-Target-Db-Version";
    public static final String DEFAULT_SOURCE_DB_HEADER = "X-Source-Db";
    public static final String DEFAULT_SCHEMA = "vast_cortex";
    public static final String DEFAULT_SESSION_TABLE = "vc_sessions";
    public static final String DEFAULT_SKILLS_TABLE = "vc_skills";
    public static final String DEFAULT_SKILL_RESOURCES_TABLE = "vc_skill_resources";
    public static final String DEFAULT_CLASSPATH_SKILLS = "skills";
    public static final String DEFAULT_WORKSPACE_DIR = ".vast-cortex-workspace";
    /** Agent Protocol 任务仓相对工作区根的子目录名。 */
    public static final String DEFAULT_AGENT_PROTOCOL_TASK_DIR = "_agent_protocol";

    private String userIdHeader = DEFAULT_USER_ID_HEADER;
    private String sessionIdHeader = DEFAULT_SESSION_ID_HEADER;
    private String tenantIdHeader = DEFAULT_TENANT_ID_HEADER;
    private String defaultTenantId = DEFAULT_TENANT_ID;
    private String schemaName = DEFAULT_SCHEMA;
    private String sessionTableName = DEFAULT_SESSION_TABLE;
    private String skillsTableName = DEFAULT_SKILLS_TABLE;
    private String skillResourcesTableName = DEFAULT_SKILL_RESOURCES_TABLE;
    private String classpathSkillsRoot = DEFAULT_CLASSPATH_SKILLS;
    private String workspaceDir = DEFAULT_WORKSPACE_DIR;
    /**
     * Agent Protocol 任务目录（绝对路径或相对工作区根）。
     * 配置键 {@code vast-cortex.agent.agent-protocol-task-dir}；缺省 {@code _agent_protocol}。
     */
    private String agentProtocolTaskDir = DEFAULT_AGENT_PROTOCOL_TASK_DIR;
    /**
     * 知识检索 filterKey → HTTP 请求头名。配置前缀 {@code vast-cortex.agent.knowledge-filter-headers}。
     */
    private Map<String, String> knowledgeFilterHeaders = defaultKnowledgeFilterHeaders();
    /**
     * 控制台会话展示层保留量。配置前缀 {@code vast-cortex.agent.session-history}。
     */
    private SessionHistory sessionHistory = new SessionHistory();
    /**
     * SSE 工具输出截断。配置前缀 {@code vast-cortex.agent.sse}。
     */
    private Sse sse = new Sse();
    /**
     * 会话 LLM 调用策略：输出预算与思考档位。配置前缀 {@code vast-cortex.agent.chat}。
     */
    private Chat chat = new Chat();
    /**
     * Docker 沙盒站点配置。配置前缀 {@code vast-cortex.agent.sandbox}。
     */
    private Sandbox sandbox = new Sandbox();

    private static Map<String, String> defaultKnowledgeFilterHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("target_version", DEFAULT_TARGET_DB_VERSION_HEADER);
        headers.put("source_db", DEFAULT_SOURCE_DB_HEADER);
        return headers;
    }

    public Path workspacePath() {
        return Path.of(workspaceDir);
    }

    public String getUserIdHeader() {
        return userIdHeader;
    }

    public void setUserIdHeader(String userIdHeader) {
        this.userIdHeader = userIdHeader;
    }

    public String getSessionIdHeader() {
        return sessionIdHeader;
    }

    public void setSessionIdHeader(String sessionIdHeader) {
        this.sessionIdHeader = sessionIdHeader;
    }

    public String getTenantIdHeader() {
        return tenantIdHeader;
    }

    public void setTenantIdHeader(String tenantIdHeader) {
        this.tenantIdHeader = tenantIdHeader;
    }

    public String getDefaultTenantId() {
        return defaultTenantId;
    }

    public void setDefaultTenantId(String defaultTenantId) {
        this.defaultTenantId = defaultTenantId;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public void setSchemaName(String schemaName) {
        this.schemaName = schemaName;
    }

    public String getSessionTableName() {
        return sessionTableName;
    }

    public void setSessionTableName(String sessionTableName) {
        this.sessionTableName = sessionTableName;
    }

    public String getSkillsTableName() {
        return skillsTableName;
    }

    public void setSkillsTableName(String skillsTableName) {
        this.skillsTableName = skillsTableName;
    }

    public String getSkillResourcesTableName() {
        return skillResourcesTableName;
    }

    public void setSkillResourcesTableName(String skillResourcesTableName) {
        this.skillResourcesTableName = skillResourcesTableName;
    }

    public String getClasspathSkillsRoot() {
        return classpathSkillsRoot;
    }

    public void setClasspathSkillsRoot(String classpathSkillsRoot) {
        this.classpathSkillsRoot = classpathSkillsRoot;
    }

    public String getWorkspaceDir() {
        return workspaceDir;
    }

    public void setWorkspaceDir(String workspaceDir) {
        this.workspaceDir = workspaceDir;
    }

    public String getAgentProtocolTaskDir() {
        return agentProtocolTaskDir;
    }

    public void setAgentProtocolTaskDir(String agentProtocolTaskDir) {
        if (agentProtocolTaskDir == null || agentProtocolTaskDir.isBlank()) {
            this.agentProtocolTaskDir = DEFAULT_AGENT_PROTOCOL_TASK_DIR;
        } else {
            this.agentProtocolTaskDir = agentProtocolTaskDir.trim();
        }
    }

    /** Agent Protocol 任务仓绝对路径：绝对配置原样使用，否则挂在工作区根下。 */
    public Path agentProtocolTaskPath() {
        Path configured = Path.of(agentProtocolTaskDir);
        if (configured.isAbsolute()) {
            return configured;
        }
        return workspacePath().resolve(configured);
    }

    public Map<String, String> getKnowledgeFilterHeaders() {
        return knowledgeFilterHeaders;
    }

    public void setKnowledgeFilterHeaders(Map<String, String> knowledgeFilterHeaders) {
        if (knowledgeFilterHeaders == null || knowledgeFilterHeaders.isEmpty()) {
            this.knowledgeFilterHeaders = defaultKnowledgeFilterHeaders();
        } else {
            this.knowledgeFilterHeaders = new LinkedHashMap<>(knowledgeFilterHeaders);
        }
    }

    public SessionHistory getSessionHistory() {
        return sessionHistory;
    }

    public void setSessionHistory(SessionHistory sessionHistory) {
        this.sessionHistory = sessionHistory == null ? new SessionHistory() : sessionHistory;
    }

    public Sse getSse() {
        return sse;
    }

    public void setSse(Sse sse) {
        this.sse = sse == null ? new Sse() : sse;
    }

    public Chat getChat() {
        return chat;
    }

    public void setChat(Chat chat) {
        this.chat = chat == null ? new Chat() : chat;
    }

    public Sandbox getSandbox() {
        return sandbox;
    }

    public void setSandbox(Sandbox sandbox) {
        this.sandbox = sandbox == null ? new Sandbox() : sandbox;
    }

    /** 沙盒工作区：配置为空时回落到 {@code {workspace-dir}/sandbox}。 */
    public Path sandboxWorkspacePath() {
        return sandbox.workspacePath(workspacePath());
    }

    /**
     * 会话 LLM 调用策略（AgentScope {@code OpenAIChatModel} 构建期注入）。
     * <p>
     * 思考型模型（如 glm-5.3）思考过程与正式回答共享 max_tokens 输出预算；
     * 不显式传预算时受端点隐性默认上限约束，长回复会被截断。
     */
    public static class Chat {

        /** 默认输出预算：与 convert 域全局预算一致，保守起步。 */
        public static final int DEFAULT_MAX_TOKENS = 16384;

        /** 全局输出预算 max_tokens；{@code 0} 表示不传该字段，受端点默认上限约束。 */
        private int maxTokens = DEFAULT_MAX_TOKENS;

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }
    }

    /**
     * SSE 工具输出字符上限；未单独配置的工具沿用 {@link #toolOutputMaxChars}。
     * <p>
     * per-tool 默认值只在 application.yml 承载（convert_ddl 等），Java 侧默认空 map——
     * 避免配置合并后代码内默认值删不掉（如删 yml 条目想回落全局默认却仍被 Java map 生效）。
     */
    public static class Sse {

        /** 全局默认上限（字符）。 */
        private int toolOutputMaxChars = AgentSessionConstants.SSE_TOOL_OUTPUT_MAX_CHARS;
        /**
         * 按工具名覆盖上限。配置项
         * {@code vast-cortex.agent.sse.tool-output-max-chars-per-tool}。
         */
        private Map<String, Integer> toolOutputMaxCharsPerTool = new LinkedHashMap<>();

        public int resolveToolOutputMaxChars(String toolName) {
            if (toolName != null && toolOutputMaxCharsPerTool != null) {
                Integer override = toolOutputMaxCharsPerTool.get(toolName);
                if (override != null && override > 0) {
                    return override;
                }
            }
            if (toolOutputMaxChars <= 0) {
                return AgentSessionConstants.SSE_TOOL_OUTPUT_MAX_CHARS;
            }
            return toolOutputMaxChars;
        }

        public int getToolOutputMaxChars() {
            return toolOutputMaxChars;
        }

        public void setToolOutputMaxChars(int toolOutputMaxChars) {
            this.toolOutputMaxChars = toolOutputMaxChars;
        }

        public Map<String, Integer> getToolOutputMaxCharsPerTool() {
            return toolOutputMaxCharsPerTool;
        }

        public void setToolOutputMaxCharsPerTool(Map<String, Integer> toolOutputMaxCharsPerTool) {
            this.toolOutputMaxCharsPerTool = toolOutputMaxCharsPerTool == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(toolOutputMaxCharsPerTool);
        }
    }

    /**
     * 控制台会话展示层保留量；各项为 {@code 0} 时表示不限制。
     */
    public static class SessionHistory {

        /** 每用户会话保留上限。 */
        private int retentionMaxPerUser = AgentSessionHistoryConstants.SESSION_RETENTION_MAX_PER_USER;
        /** 每用户置顶上限。 */
        private int pinnedMaxPerUser = AgentSessionHistoryConstants.SESSION_PINNED_MAX_PER_USER;
        /** 每会话消息保留上限。 */
        private int messageRetentionMaxPerSession =
                AgentSessionHistoryConstants.MESSAGE_RETENTION_MAX_PER_SESSION;

        public int getRetentionMaxPerUser() {
            return retentionMaxPerUser;
        }

        public void setRetentionMaxPerUser(int retentionMaxPerUser) {
            this.retentionMaxPerUser = retentionMaxPerUser;
        }

        public int getPinnedMaxPerUser() {
            return pinnedMaxPerUser;
        }

        public void setPinnedMaxPerUser(int pinnedMaxPerUser) {
            this.pinnedMaxPerUser = pinnedMaxPerUser;
        }

        public int getMessageRetentionMaxPerSession() {
            return messageRetentionMaxPerSession;
        }

        public void setMessageRetentionMaxPerSession(int messageRetentionMaxPerSession) {
            this.messageRetentionMaxPerSession = messageRetentionMaxPerSession;
        }
    }

    /**
     * 站点级 Docker 沙盒开关、白名单与资源限制。
     */
    public static class Sandbox {

        public static final String DEFAULT_BACKEND = "DOCKER";
        public static final String DEFAULT_IMAGE = "vastcortex-agent-sandbox:3.13";
        public static final String DEFAULT_MEMORY_LIMIT = "1g";
        public static final int DEFAULT_CPU_COUNT = 1;
        public static final int DEFAULT_PIDS_LIMIT = 256;
        public static final String DEFAULT_NETWORK = "none";
        public static final String NETWORK_BRIDGE = "bridge";
        public static final String WORKSPACE_SUBDIR = "sandbox";

        private boolean enabled = false;
        private String backend = DEFAULT_BACKEND;
        private String defaultImage = DEFAULT_IMAGE;
        private List<String> allowedImages = new ArrayList<>(List.of(DEFAULT_IMAGE));
        private String memoryLimit = DEFAULT_MEMORY_LIMIT;
        private int cpuCount = DEFAULT_CPU_COUNT;
        private int pidsLimit = DEFAULT_PIDS_LIMIT;
        private String network = DEFAULT_NETWORK;
        private String workspaceRoot = "";
        private boolean requireSandboxForShell = false;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBackend() {
            return backend;
        }

        public void setBackend(String backend) {
            this.backend = backend;
        }

        public String getDefaultImage() {
            return defaultImage;
        }

        public void setDefaultImage(String defaultImage) {
            this.defaultImage = defaultImage;
        }

        public List<String> getAllowedImages() {
            return allowedImages;
        }

        public void setAllowedImages(List<String> allowedImages) {
            this.allowedImages = allowedImages == null
                    ? new ArrayList<>()
                    : new ArrayList<>(allowedImages);
        }

        public String getMemoryLimit() {
            return memoryLimit;
        }

        public void setMemoryLimit(String memoryLimit) {
            this.memoryLimit = memoryLimit;
        }

        public int getCpuCount() {
            return cpuCount;
        }

        public void setCpuCount(int cpuCount) {
            this.cpuCount = cpuCount;
        }

        public int getPidsLimit() {
            return pidsLimit;
        }

        public void setPidsLimit(int pidsLimit) {
            this.pidsLimit = pidsLimit;
        }

        public String getNetwork() {
            return network;
        }

        public void setNetwork(String network) {
            this.network = network;
        }

        public String getWorkspaceRoot() {
            return workspaceRoot;
        }

        public void setWorkspaceRoot(String workspaceRoot) {
            this.workspaceRoot = workspaceRoot;
        }

        public boolean isRequireSandboxForShell() {
            return requireSandboxForShell;
        }

        public void setRequireSandboxForShell(boolean requireSandboxForShell) {
            this.requireSandboxForShell = requireSandboxForShell;
        }

        public String resolvedDefaultImage() {
            if (defaultImage == null || defaultImage.isBlank()) {
                return DEFAULT_IMAGE;
            }
            return defaultImage.trim();
        }

        public List<String> resolvedAllowedImages() {
            LinkedHashSet<String> names = new LinkedHashSet<>();
            if (allowedImages != null) {
                for (String item : allowedImages) {
                    if (item != null && !item.isBlank()) {
                        names.add(item.trim());
                    }
                }
            }
            if (names.isEmpty()) {
                names.add(resolvedDefaultImage());
            }
            return List.copyOf(names);
        }

        public boolean imageAllowed(String image) {
            if (image == null || image.isBlank()) {
                return false;
            }
            String trimmed = image.trim();
            for (String allowed : resolvedAllowedImages()) {
                if (allowed.equals(trimmed)) {
                    return true;
                }
            }
            return false;
        }

        public Path workspacePath(Path agentWorkspaceRoot) {
            if (workspaceRoot != null && !workspaceRoot.isBlank()) {
                return Path.of(workspaceRoot.trim());
            }
            Path root = agentWorkspaceRoot == null ? Path.of(DEFAULT_WORKSPACE_DIR) : agentWorkspaceRoot;
            return root.resolve(WORKSPACE_SUBDIR);
        }
    }
}
