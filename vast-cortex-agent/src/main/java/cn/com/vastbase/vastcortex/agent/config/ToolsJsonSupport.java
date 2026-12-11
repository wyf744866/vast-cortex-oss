package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.agent.toolscope.sync.CorpusToolkitSync;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 加载 classpath {@code tools.json}：禁止 {@code mcpServers}。
 * <p>
 * {@code allow} 为空时不设白名单，{@code ToolFilter} 只按 {@code deny} 删除。
 * 测一测写禁令以 {@code tools.json} 的 {@code deny} 为准，不与目录常量交叉校验。
 * {@code allow} 非空时仍是封闭名单：merge 后已启用语料库的 search 工具、随包 Skill 的
 * {@code requiredTools} 都必须在其中，否则启动失败。
 * 业务工具（如 {@code convert_ddl}）仍只应进入对应 {@code SkillToolGroup}。
 */
@Component
public class ToolsJsonSupport {

    public static final String CLASSPATH_TOOLS_JSON = "tools.json";
    private static final Logger log = LoggerFactory.getLogger(ToolsJsonSupport.class);
    private static final String MCP_SERVERS = "mcpServers";
    private static final String ALLOW = "allow";
    private static final String DENY = "deny";

    private final ObjectMapper objectMapper;

    public ToolsJsonSupport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ToolsConfig loadAndValidate() {
        ClassPathResource resource = new ClassPathResource(CLASSPATH_TOOLS_JSON);
        if (!resource.exists()) {
            throw new IllegalStateException("classpath:" + CLASSPATH_TOOLS_JSON + " is required");
        }
        JsonNode root;
        try (InputStream in = resource.getInputStream()) {
            root = objectMapper.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read " + CLASSPATH_TOOLS_JSON, e);
        }
        return toValidatedConfig(root, "classpath:" + CLASSPATH_TOOLS_JSON);
    }

    /**
     * {@code allow} 非空时，把已启用语料库的 {@code search_{key}} 并进去。
     * {@code allow} 为空表示不设白名单，保持为空，避免合并出一份新的封闭名单。
     */
    public ToolsConfig mergeCorpusSearchTools(ToolsConfig config, CorpusRegistry corpusRegistry) {
        if (config == null) {
            throw new IllegalStateException("tools config is required");
        }
        if (corpusRegistry == null) {
            throw new IllegalStateException("corpus registry is required");
        }
        List<String> configuredAllow = config.getAllow() == null ? List.of() : config.getAllow();
        if (configuredAllow.isEmpty()) {
            ToolsConfig open = new ToolsConfig();
            open.setAllow(List.of());
            open.setDeny(config.getDeny());
            return open;
        }
        List<CorpusDefinition> enabled = corpusRegistry.listEnabled();
        List<String> allow = new ArrayList<>(configuredAllow);
        Set<String> allowSet = new LinkedHashSet<>(allow);
        for (CorpusDefinition definition : enabled) {
            allowSet.addAll(CorpusToolkitSync.toolNamesFor(definition.key()));
        }
        ToolsConfig merged = new ToolsConfig();
        merged.setAllow(new ArrayList<>(allowSet));
        merged.setDeny(config.getDeny());
        validateMergedAllowIncludesEnabledCorpora(merged, enabled);
        return merged;
    }

    /**
     * merge 后的 allow 须包含 {@code enabledCorpora} 中每个库的 {@code search_{key}}，防止 ToolFilter 误删检索工具。
     */
    public void validateMergedAllowIncludesEnabledCorpora(
            ToolsConfig merged, List<CorpusDefinition> enabledCorpora) {
        if (merged == null) {
            throw new IllegalStateException("merged tools config is required");
        }
        if (enabledCorpora == null) {
            throw new IllegalStateException("enabled corpora list is required");
        }
        List<String> allow = merged.getAllow();
        if (allow == null || allow.isEmpty()) {
            return;
        }
        Set<String> allowSet = new HashSet<>(allow);
        List<String> missing = new ArrayList<>();
        for (CorpusDefinition definition : enabledCorpora) {
            for (String toolName : CorpusToolkitSync.toolNamesFor(definition.key())) {
                if (!allowSet.contains(toolName)) {
                    missing.add(toolName);
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "merged allow list omitted enabled corpus search tools: " + missing);
        }
    }

    /**
     * {@code allow} 非空时，随包 Skill 的 {@code requiredTools} 必须出现在其中，否则启动失败。
     * {@code allow} 为空时不检查白名单。无论哪种，{@code requiredTools} 都不能写进 {@code deny}。
     */
    public void validateBundledSkillRequiredToolsInAllow(
            ToolsConfig config, AgentSkillRepository bundledSkills) {
        if (config == null) {
            throw new IllegalStateException("tools config is required");
        }
        if (bundledSkills == null) {
            return;
        }
        List<AgentSkill> skills = bundledSkills.getAllSkills();
        if (skills == null || skills.isEmpty()) {
            return;
        }
        List<String> allow = config.getAllow();
        boolean closedAllow = allow != null && !allow.isEmpty();
        Set<String> allowSet = closedAllow ? new HashSet<>(allow) : Set.of();
        List<String> deny = config.getDeny() == null ? List.of() : config.getDeny();
        Set<String> denySet = new HashSet<>(deny);
        List<String> missing = new ArrayList<>();
        List<String> blocked = new ArrayList<>();
        for (AgentSkill skill : skills) {
            if (skill == null) {
                continue;
            }
            for (String toolName : SkillMetadata.requiredTools(skill.getMetadata())) {
                if (denySet.contains(toolName) && !blocked.contains(toolName)) {
                    blocked.add(toolName);
                }
                if (closedAllow && !allowSet.contains(toolName) && !missing.contains(toolName)) {
                    missing.add(toolName);
                }
            }
        }
        if (!blocked.isEmpty()) {
            throw new IllegalStateException(
                    "tools.json deny blocks bundled skill requiredTools: " + blocked);
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "tools.json allow omitted bundled skill requiredTools: " + missing);
        }
    }

    public void validateFile(Path path) {
        JsonNode root;
        try (InputStream in = Files.newInputStream(path)) {
            root = objectMapper.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read " + path, e);
        }
        toValidatedConfig(root, path.toString());
    }

    public ToolsConfig toValidatedConfig(JsonNode root, String source) {
        if (root == null || !root.isObject()) {
            throw new IllegalStateException(source + " must be a JSON object");
        }
        if (declaresMcpServers(root)) {
            throw new IllegalStateException(source + " must not declare mcpServers; MCP is closed in T1");
        }
        ToolsConfig config = new ToolsConfig();
        List<String> allow = stringList(root.get(ALLOW));
        List<String> deny = stringList(root.get(DENY));
        config.setAllow(allow);
        config.setDeny(deny);
        log.info("tools.json loaded from {}: allow={}, deny={}", source, allow, deny);
        return config;
    }

    static boolean declaresMcpServers(JsonNode root) {
        if (root == null || !root.has(MCP_SERVERS)) {
            return false;
        }
        JsonNode mcp = root.get(MCP_SERVERS);
        if (mcp == null || mcp.isNull()) {
            return false;
        }
        if (mcp.isObject() && mcp.isEmpty()) {
            return false;
        }
        return !mcp.isArray() || !mcp.isEmpty();
    }

    private static List<String> stringList(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return out;
        }
        Iterator<JsonNode> it = node.elements();
        while (it.hasNext()) {
            JsonNode n = it.next();
            if (n != null && n.isTextual()) {
                out.add(n.asText());
            }
        }
        return out;
    }
}
