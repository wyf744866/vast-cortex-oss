package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 定义配置，也是会话快照冻结后的同一形状。字段名即 JSON 键名。
 * {@code allSkills} 缺省为 true，此时忽略 {@code skills}，之后新增的 Skill 也算选中。
 * {@code allSkills} 为 false 时 {@code skills} 为显式名单，空列表表示一个都不选。
 * {@code mcps} 始终是显式登记 name 列表，空列表表示不挂 MCP。
 * {@code builtins} 省略或 JSON {@code null} 收成不写盘内置工具；显式空数组表示一个都没有。
 * {@code builtins} 不得含 {@code execute}；shell 能力由 {@code shell} 表达，缺省 false。
 * {@code knowledges} 省略或 null 视为 {@code { local: [], remote: [] }}。
 * {@code runtime} 省略或 null 按 AgentScope 现网默认补齐。
 * {@code sandbox} 省略或 null 按 {@code LOCAL} / 空镜像 / {@code USER} 补齐。
 */
@JsonDeserialize(builder = AgentDefinitionConfig.Builder.class)
public final class AgentDefinitionConfig {

    private final String systemPrompt;
    private final String modelId;
    private final boolean allSkills;
    private final List<String> skills;
    private final List<String> mcps;
    private final List<String> builtins;
    private final boolean shell;
    private final AgentKnowledges knowledges;
    private final AgentRuntimeConfig runtime;
    private final AgentSandboxConfig sandbox;

    private AgentDefinitionConfig(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            boolean shell,
            AgentKnowledges knowledges,
            AgentRuntimeConfig runtime,
            AgentSandboxConfig sandbox) {
        this.systemPrompt = systemPrompt;
        this.modelId = modelId;
        this.allSkills = allSkills;
        this.skills = skills;
        this.mcps = mcps;
        this.builtins = builtins;
        this.shell = shell;
        this.knowledges = knowledges;
        this.runtime = runtime;
        this.sandbox = sandbox;
    }

    public static AgentDefinitionConfig of(
            String systemPrompt, String modelId, boolean allSkills, List<String> skills) {
        return of(systemPrompt, modelId, allSkills, skills, List.of());
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps) {
        return create(systemPrompt, modelId, allSkills, skills, mcps, null, null, null, null, null);
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins) {
        return create(
                systemPrompt, modelId, allSkills, skills, mcps, builtins, null, null, null, null);
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            boolean shell) {
        return create(
                systemPrompt, modelId, allSkills, skills, mcps, builtins, shell, null, null, null);
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            boolean shell,
            AgentKnowledges knowledges) {
        return create(
                systemPrompt,
                modelId,
                allSkills,
                skills,
                mcps,
                builtins,
                shell,
                knowledges,
                null,
                null);
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            boolean shell,
            AgentKnowledges knowledges,
            AgentRuntimeConfig runtime) {
        return create(
                systemPrompt,
                modelId,
                allSkills,
                skills,
                mcps,
                builtins,
                shell,
                knowledges,
                runtime,
                null);
    }

    public static AgentDefinitionConfig of(
            String systemPrompt,
            String modelId,
            boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            boolean shell,
            AgentKnowledges knowledges,
            AgentRuntimeConfig runtime,
            AgentSandboxConfig sandbox) {
        return create(
                systemPrompt,
                modelId,
                allSkills,
                skills,
                mcps,
                builtins,
                shell,
                knowledges,
                runtime,
                sandbox);
    }

    public static AgentDefinitionConfig defaults() {
        return create("", "", true, List.of(), List.of(), null, null, null, null, null);
    }

    @JsonProperty("systemPrompt")
    public String systemPrompt() {
        return systemPrompt;
    }

    @JsonProperty("modelId")
    public String modelId() {
        return modelId;
    }

    @JsonProperty("allSkills")
    public boolean allSkills() {
        return allSkills;
    }

    /** {@code allSkills} 为真时恒为空列表。 */
    @JsonProperty("skills")
    public List<String> skills() {
        return skills;
    }

    /** 显式 MCP 登记 name；空列表表示不挂。 */
    @JsonProperty("mcps")
    public List<String> mcps() {
        return mcps;
    }

    /** AgentScope 内置工具名（不含 execute）。空列表表示一个都没有。 */
    @JsonProperty("builtins")
    public List<String> builtins() {
        return builtins;
    }

    /** 是否启用 shell 能力；缺省 false。 */
    @JsonProperty("shell")
    public boolean shell() {
        return shell;
    }

    /** 显式知识范围；永不 null。 */
    @JsonProperty("knowledges")
    public AgentKnowledges knowledges() {
        return knowledges;
    }

    /** 运行限额与上下文策略；永不 null。 */
    @JsonProperty("runtime")
    public AgentRuntimeConfig runtime() {
        return runtime;
    }

    /** 沙盒模式 / 镜像 / 隔离粒度；永不 null。 */
    @JsonProperty("sandbox")
    public AgentSandboxConfig sandbox() {
        return sandbox;
    }

    public boolean followSystemDefaultModel() {
        return modelId.isBlank();
    }

    /** 校验提示词长度上限。 */
    public void requireWithinLimits() {
        if (systemPrompt.length() > AgentDefinitionConstants.SYSTEM_PROMPT_MAX_CHARS) {
            throw new VastCortexBadRequestException(
                    "systemPrompt exceeds "
                            + AgentDefinitionConstants.SYSTEM_PROMPT_MAX_CHARS
                            + " characters");
        }
    }

    /**
     * {@code allSkills} 为 null 视为 true。列表 null 视为空，但 {@code builtins} 为 null 时收成不写盘缺省名单。
     * {@code shell} 省略或 null 为 false。{@code knowledges} 省略或 null 为空范围。
     * {@code runtime} 省略或 null 按 AgentScope 现网默认补齐。
     * {@code sandbox} 省略或 null 按 LOCAL 缺省补齐。
     * 名称去空白、去重。{@code allSkills} 为真时不读取 {@code skills}。
     */
    private static AgentDefinitionConfig create(
            String systemPrompt,
            String modelId,
            Boolean allSkills,
            List<String> skills,
            List<String> mcps,
            List<String> builtins,
            Boolean shell,
            AgentKnowledges knowledges,
            AgentRuntimeConfig runtime,
            AgentSandboxConfig sandbox) {
        String prompt = systemPrompt == null ? "" : systemPrompt;
        String resolvedModelId = modelId == null ? "" : modelId;
        boolean all = allSkills == null || allSkills;
        List<String> skillNames = all ? List.of() : normalizeNames(skills, "config.skills");
        List<String> mcpNames = normalizeNames(mcps, "config.mcps");
        if (mcpNames.size() > AgentDefinitionConstants.MCPS_MAX_ITEMS) {
            throw new VastCortexBadRequestException(
                    "mcps exceeds " + AgentDefinitionConstants.MCPS_MAX_ITEMS);
        }
        List<String> builtinNames = builtins == null
                ? BuiltinToolCatalog.readOnlyDefaults()
                : normalizeNames(builtins, "config.builtins");
        BuiltinToolCatalog.requireKnown(builtinNames);
        if (builtinNames.size() > AgentDefinitionConstants.BUILTINS_MAX_ITEMS) {
            throw new VastCortexBadRequestException(
                    "builtins exceeds " + AgentDefinitionConstants.BUILTINS_MAX_ITEMS);
        }
        boolean shellEnabled = shell != null && shell;
        AgentKnowledges knowledgeScope = knowledges == null ? AgentKnowledges.empty() : knowledges;
        AgentRuntimeConfig runtimeConfig =
                runtime == null ? AgentRuntimeConfig.defaults() : runtime;
        AgentSandboxConfig sandboxConfig =
                sandbox == null ? AgentSandboxConfig.defaults() : sandbox;
        return new AgentDefinitionConfig(
                prompt,
                resolvedModelId,
                all,
                skillNames,
                mcpNames,
                builtinNames,
                shellEnabled,
                knowledgeScope,
                runtimeConfig,
                sandboxConfig);
    }

    private static List<String> normalizeNames(List<String> raw, String field) {
        if (raw == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String item : raw) {
            String name = item == null ? "" : item.trim();
            if (name.isEmpty()) {
                throw new VastCortexBadRequestException(field + " item must not be blank");
            }
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        return List.copyOf(names);
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private String systemPrompt;
        private String modelId;
        private Boolean allSkills;
        private List<String> skills;
        private List<String> mcps;
        private List<String> builtins;
        private Boolean shell;
        private AgentKnowledges knowledges;
        private AgentRuntimeConfig runtime;
        private AgentSandboxConfig sandbox;

        public Builder systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public Builder modelId(String modelId) {
            this.modelId = modelId;
            return this;
        }

        public Builder allSkills(Boolean allSkills) {
            this.allSkills = allSkills;
            return this;
        }

        public Builder skills(List<String> skills) {
            this.skills = skills;
            return this;
        }

        public Builder mcps(List<String> mcps) {
            this.mcps = mcps;
            return this;
        }

        public Builder builtins(List<String> builtins) {
            this.builtins = builtins;
            return this;
        }

        public Builder shell(Boolean shell) {
            this.shell = shell;
            return this;
        }

        public Builder knowledges(AgentKnowledges knowledges) {
            this.knowledges = knowledges;
            return this;
        }

        public Builder runtime(AgentRuntimeConfig runtime) {
            this.runtime = runtime;
            return this;
        }

        public Builder sandbox(AgentSandboxConfig sandbox) {
            this.sandbox = sandbox;
            return this;
        }

        @JsonAnySetter
        public void unknown(String name, Object ignored) {
            throw new VastCortexBadRequestException("unknown config field: " + name);
        }

        public AgentDefinitionConfig build() {
            return create(
                    systemPrompt,
                    modelId,
                    allSkills,
                    skills,
                    mcps,
                    builtins,
                    shell,
                    knowledges,
                    runtime,
                    sandbox);
        }
    }
}
