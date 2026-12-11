package cn.com.vastbase.vastcortex.agent.skill.catalog;

import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行期仓库覆盖随包内置：同名技能以后注册的仓库为准（Harness 后注册赢）。
 * 本包装给管理面查询实际生效来源。
 * <p>
 * effective 视图按租户缓存：工具可见性等热路径每轮都要读，不能每次都打全表。
 * 缓存在 {@link #invalidateEffectiveCache()} 后重建；skill 数据的受支持写点统一经
 * {@code RuntimeSkillWriter.save}（启停 / 安装 confirm），保存后即失效。直改库需重启生效。
 */
public class OverlaySkillCatalog {

    public static final String SOURCE_BUNDLED = "bundled";
    public static final String SOURCE_RUNTIME = "runtime";

    private final AgentSkillRepository bundled;
    private final AgentSkillRepository runtime;
    private final ConcurrentHashMap<String, LinkedHashMap<String, SkillView>> effectiveByTenant =
            new ConcurrentHashMap<>();

    public OverlaySkillCatalog(AgentSkillRepository bundled, AgentSkillRepository runtime) {
        this.bundled = bundled;
        this.runtime = runtime;
    }

    public AgentSkillRepository bundled() {
        return bundled;
    }

    public AgentSkillRepository runtime() {
        return runtime;
    }

    /** skill 数据写盘后调用，让下一次 effective 查询重建视图。 */
    public void invalidateEffectiveCache() {
        effectiveByTenant.clear();
    }

    public List<SkillView> listEffective(String tenantId) {
        return new ArrayList<>(effectiveByTenant(tenantId).values());
    }

    /** 返回可任意使用的拷贝；同名覆盖语义与 {@link #listEffective} 一致。 */
    public Map<String, SkillView> mapEffective(String tenantId) {
        return new LinkedHashMap<>(effectiveByTenant(tenantId));
    }

    public SkillView getEffective(String name, String tenantId) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return effectiveByTenant(tenantId).get(name);
    }

    private LinkedHashMap<String, SkillView> effectiveByTenant(String tenantId) {
        String key = tenantId == null ? "" : tenantId;
        return effectiveByTenant.computeIfAbsent(key, k -> loadEffective(tenantId));
    }

    private LinkedHashMap<String, SkillView> loadEffective(String tenantId) {
        LinkedHashMap<String, SkillView> byName = new LinkedHashMap<>();
        if (bundled != null) {
            List<AgentSkill> skills = bundled.getAllSkills();
            for (AgentSkill skill : skills) {
                byName.put(skill.getName(), toView(skill, SOURCE_BUNDLED));
            }
        }
        if (runtime != null) {
            List<AgentSkill> skills = runtime.getAllSkills();
            for (AgentSkill skill : skills) {
                Map<String, Object> meta = SkillMetadata.normalize(skill.getMetadata());
                Object skillTenant = meta.get(SkillMetadata.TENANT_ID_KEY);
                if (tenantId != null && !tenantId.isBlank()
                        && skillTenant != null && !tenantId.equals(skillTenant.toString())) {
                    continue;
                }
                byName.put(skill.getName(), toView(skill, SOURCE_RUNTIME));
            }
        }
        return byName;
    }

    public boolean isBundledName(String name) {
        if (bundled == null || name == null) {
            return false;
        }
        return bundled.skillExists(name);
    }

    public AgentSkillRepositoryInfo bundledInfo() {
        if (bundled == null) {
            return null;
        }
        return bundled.getRepositoryInfo();
    }

    private static SkillView toView(AgentSkill skill, String source) {
        Map<String, Object> meta = SkillMetadata.normalize(skill.getMetadata());
        return new SkillView(
                skill.getName(),
                skill.getDescription(),
                source,
                SkillMetadata.enabled(meta),
                meta);
    }

    public record SkillView(
            String name,
            String description,
            String source,
            boolean enabled,
            Map<String, Object> metadata) {
    }
}
