package cn.com.vastbase.vastcortex.agent.skill.admin;

import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * runtime Skill 唯一写入口：save / delete + 失效 effective 缓存。
 * <p>
 * PostgresSkillRepository.getSkill 缺名抛 IAE，存在性判断必须用 {@link #runtimeExists}。
 */
@Component
public class RuntimeSkillWriter {

    private final OverlaySkillCatalog catalog;

    public RuntimeSkillWriter(OverlaySkillCatalog catalog) {
        this.catalog = catalog;
    }

    public boolean runtimeExists(String name) {
        AgentSkillRepository runtime = catalog.runtime();
        if (runtime == null || name == null || name.isBlank()) {
            return false;
        }
        return runtime.skillExists(name);
    }

    public AgentSkill requireExisting(String name) {
        AgentSkillRepository runtime = requireRuntime();
        if (!runtime.skillExists(name)) {
            throw new VastCortexNotFoundException("skill not found in runtime repository: " + name);
        }
        try {
            AgentSkill skill = runtime.getSkill(name);
            if (skill == null) {
                throw new VastCortexNotFoundException("skill not found in runtime repository: " + name);
            }
            return skill;
        } catch (IllegalArgumentException ex) {
            throw new VastCortexNotFoundException("skill not found in runtime repository: " + name);
        }
    }

    /**
     * @param lookupTenant 写入后 {@link OverlaySkillCatalog#getEffective} 使用的租户
     */
    public OverlaySkillCatalog.SkillView save(AgentSkill skill, String lookupTenant) {
        AgentSkillRepository runtime = requireRuntime();
        List<AgentSkill> batch = new ArrayList<>();
        batch.add(skill);
        boolean saved = runtime.save(batch, true);
        if (!saved) {
            throw new VastCortexConflictException("failed to save skill: repository is read-only or write failed");
        }
        catalog.invalidateEffectiveCache();
        OverlaySkillCatalog.SkillView view = catalog.getEffective(skill.getName(), lookupTenant);
        if (view == null) {
            throw new VastCortexNotFoundException("skill saved but not visible in effective catalog: "
                    + skill.getName());
        }
        return view;
    }

    public void delete(String name) {
        AgentSkillRepository runtime = requireRuntime();
        if (name == null || name.isBlank()) {
            throw new VastCortexNotFoundException("skill not found in runtime repository");
        }
        if (!runtime.skillExists(name)) {
            throw new VastCortexNotFoundException("skill not found in runtime repository: " + name);
        }
        if (!runtime.isWriteable()) {
            throw new VastCortexConflictException("failed to delete skill: repository is read-only");
        }
        boolean deleted = runtime.delete(name);
        if (!deleted) {
            throw new VastCortexConflictException("failed to delete skill: " + name);
        }
        catalog.invalidateEffectiveCache();
    }

    public static Map<String, Object> stampIdentity(
            Map<String, Object> rawMetadata,
            String name,
            String description,
            String tenantId) {
        Map<String, Object> meta = SkillMetadata.normalize(
                rawMetadata == null ? new LinkedHashMap<>() : new LinkedHashMap<>(rawMetadata));
        meta.put(SkillMetadata.NAME_KEY, name);
        meta.put(SkillMetadata.DESCRIPTION_KEY, description);
        meta.put(SkillMetadata.TENANT_ID_KEY, tenantId);
        return meta;
    }

    private AgentSkillRepository requireRuntime() {
        AgentSkillRepository runtime = catalog.runtime();
        if (runtime == null) {
            throw new VastCortexNotFoundException("runtime skill repository is not available");
        }
        return runtime;
    }
}
