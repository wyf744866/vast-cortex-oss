package cn.com.vastbase.vastcortex.agent.skill.assemble;

import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.agent.tool.SkillBoundToolRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.SkillToolGroup;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按 Skill 元数据装配 {@link SkillToolGroup}：{@code requiredTools} 从 {@link SkillBoundToolRegistry}
 * 首次注册进组；{@code knowledgeCorpora} 引用已由语料同步挂上的 {@code search_*}。
 * 只纳入声明的语料，不按 Skill 名隐式并入 MANAGED。
 * 须在语料 {@code search_*} 同步之后调用；启动由 {@code HarnessAgentConfiguration} 编排，
 * 热更由 {@code CorpusToolkitSyncListener} 在语料变更后触发。
 */
@Component
public class SkillToolGroupAssembler {

    private static final Logger log = LoggerFactory.getLogger(SkillToolGroupAssembler.class);

    private final OverlaySkillCatalog skillCatalog;
    private final SkillBoundToolRegistry skillBoundToolRegistry;
    private final CorpusRegistry corpusRegistry;

    public SkillToolGroupAssembler(
            OverlaySkillCatalog skillCatalog,
            SkillBoundToolRegistry skillBoundToolRegistry,
            CorpusRegistry corpusRegistry) {
        this.skillCatalog = skillCatalog;
        this.skillBoundToolRegistry = skillBoundToolRegistry;
        this.corpusRegistry = corpusRegistry;
    }

    /**
     * 拆除并重建全部 Skill 绑定组（语料工具变更后也须调用，因组成员可能含 {@code search_*}）。
     */
    public void rebuild(Toolkit toolkit) {
        rebuild(toolkit, indexEnabledCorpora());
    }

    private void rebuild(Toolkit toolkit, Map<String, CorpusDefinition> enabledByKey) {
        Map<String, AgentSkill> skills = collectSkills(skillCatalog);
        List<String> existingSkillGroups = new ArrayList<>();
        for (AgentSkill skill : skills.values()) {
            if (hasSkillToolBinding(skill)) {
                existingSkillGroups.add(CorpusToolConstants.skillKnowledgeGroupName(skill.getName()));
            }
        }
        if (!existingSkillGroups.isEmpty()) {
            toolkit.removeToolGroups(existingSkillGroups);
        }
        for (AgentSkill skill : skills.values()) {
            if (!hasSkillToolBinding(skill)) {
                continue;
            }
            registerOneSkillGroup(toolkit, enabledByKey, skill);
        }
    }

    private void registerOneSkillGroup(
            Toolkit toolkit, Map<String, CorpusDefinition> enabledByKey, AgentSkill skill) {
        List<String> corpora = SkillMetadata.knowledgeCorpora(skill.getMetadata());
        List<String> requiredTools = SkillMetadata.requiredTools(skill.getMetadata());
        Set<String> toolNames = new LinkedHashSet<>();
        for (String rawKey : corpora) {
            CorpusKey key = resolveCorpusKey(rawKey, enabledByKey);
            if (key == null) {
                continue;
            }
            toolNames.add(CorpusToolConstants.toolNameForCorpus(key.value()));
        }
        toolNames.addAll(requiredTools);
        if (toolNames.isEmpty()) {
            return;
        }
        String groupName = CorpusToolConstants.skillKnowledgeGroupName(skill.getName());
        SkillToolGroup group = SkillToolGroup.skillBuilder()
                .name(groupName)
                .description("Bound tools for skill " + skill.getName())
                .active(false)
                .activateOnSkill(skill.getName())
                .tools(toolNames)
                .build();
        toolkit.registerToolGroup(group);
        bindToolsToSkillGroup(toolkit, skill.getName(), groupName, toolNames, requiredTools);
        log.info("Registered SkillToolGroup {} for skill {} tools={}", groupName, skill.getName(), toolNames);
    }

    private void bindToolsToSkillGroup(
            Toolkit toolkit,
            String skillName,
            String groupName,
            Set<String> toolNames,
            List<String> requiredTools) {
        Set<String> required = new LinkedHashSet<>();
        if (requiredTools != null) {
            required.addAll(requiredTools);
        }
        for (String toolName : toolNames) {
            AgentTool tool = toolkit.getTool(toolName);
            if (tool == null) {
                tool = skillBoundToolRegistry.get(toolName);
            }
            if (tool == null) {
                if (required.contains(toolName)) {
                    throw new IllegalStateException(
                            "Skill '" + skillName + "' requiredTools missing implementation: " + toolName);
                }
                log.warn(
                        "Skill {} group {} references tool {} but it is not registered; skipping",
                        skillName,
                        groupName,
                        toolName);
                continue;
            }
            toolkit.registration().agentTool(tool).group(groupName).apply();
        }
        for (String requiredName : required) {
            if (toolkit.getTool(requiredName) == null) {
                throw new IllegalStateException(
                        "Skill '" + skillName + "' requiredTools not bound into Toolkit: " + requiredName);
            }
        }
    }

    private static boolean hasSkillToolBinding(AgentSkill skill) {
        Map<String, Object> metadata = skill.getMetadata();
        if (!SkillMetadata.knowledgeCorpora(metadata).isEmpty()) {
            return true;
        }
        return !SkillMetadata.requiredTools(metadata).isEmpty();
    }

    private CorpusKey resolveCorpusKey(String rawKey, Map<String, CorpusDefinition> enabledByKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        try {
            CorpusKey key = CorpusKey.of(rawKey.trim());
            if (!enabledByKey.containsKey(key.value())) {
                log.warn("Skill knowledgeCorpora references unknown or disabled corpus: {}", rawKey);
                return null;
            }
            return key;
        } catch (RuntimeException e) {
            log.warn("Invalid knowledgeCorpora key '{}': {}", rawKey, e.getMessage());
            return null;
        }
    }

    private Map<String, CorpusDefinition> indexEnabledCorpora() {
        Map<String, CorpusDefinition> out = new LinkedHashMap<>();
        for (CorpusDefinition definition : corpusRegistry.listEnabled()) {
            out.put(definition.key().value(), definition);
        }
        return out;
    }

    private static Map<String, AgentSkill> collectSkills(OverlaySkillCatalog catalog) {
        Map<String, AgentSkill> byName = new LinkedHashMap<>();
        appendSkills(byName, catalog.bundled());
        appendSkills(byName, catalog.runtime());
        return byName;
    }

    private static void appendSkills(Map<String, AgentSkill> byName, AgentSkillRepository repository) {
        if (repository == null) {
            return;
        }
        List<AgentSkill> skills = repository.getAllSkills();
        if (skills == null) {
            return;
        }
        for (AgentSkill skill : skills) {
            byName.put(skill.getName(), skill);
        }
    }
}
