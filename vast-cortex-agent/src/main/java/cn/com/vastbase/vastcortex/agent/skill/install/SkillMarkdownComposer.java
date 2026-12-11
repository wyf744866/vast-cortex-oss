package cn.com.vastbase.vastcortex.agent.skill.install;

import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import io.agentscope.core.skill.util.MarkdownSkillParser;

import java.util.*;

/**
 * 将控制台手录字段组装为本仓方言 {@code SKILL.md}，再交同一解析路径。
 */
public final class SkillMarkdownComposer {

    private SkillMarkdownComposer() {
    }

    public static String compose(
            String name,
            String description,
            String body,
            Integer schemaVersion,
            String maxCapability,
            List<String> requiredTools,
            List<String> knowledgeCorpora,
            Boolean enabled) {
        SkillNameRules.requireValid(name);
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("description is required");
        }
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("skill body is required");
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put(SkillMetadata.NAME_KEY, name.trim());
        meta.put(SkillMetadata.DESCRIPTION_KEY, description.trim());
        meta.put(SkillMetadata.SCHEMA_VERSION_KEY, Objects.requireNonNullElse(schemaVersion, SkillMetadata.DEFAULT_SCHEMA_VERSION));
        if (maxCapability != null && !maxCapability.isBlank()) {
            meta.put(SkillMetadata.MAX_CAPABILITY_KEY, maxCapability.trim());
        } else {
            meta.put(SkillMetadata.MAX_CAPABILITY_KEY, SkillMetadata.DEFAULT_MAX_CAPABILITY);
        }
        meta.put(SkillMetadata.REQUIRED_TOOLS_KEY, normalizeStringList(requiredTools));
        meta.put(SkillMetadata.KNOWLEDGE_CORPORA_KEY, normalizeStringList(knowledgeCorpora));
        meta.put(SkillMetadata.ENABLED_KEY, Objects.requireNonNullElse(enabled, Boolean.TRUE));
        meta = SkillMetadata.normalize(meta);
        return MarkdownSkillParser.generate(meta, body.trim());
    }

    private static List<String> normalizeStringList(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String value = item.trim();
            if (value.isEmpty()) {
                continue;
            }
            if (!out.contains(value)) {
                out.add(value);
            }
        }
        return List.copyOf(out);
    }
}
