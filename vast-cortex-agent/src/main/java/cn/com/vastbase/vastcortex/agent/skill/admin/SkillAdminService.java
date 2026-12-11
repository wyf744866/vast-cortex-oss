package cn.com.vastbase.vastcortex.agent.skill.admin;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.skill.install.SkillPackageLoader;
import cn.com.vastbase.vastcortex.agent.tool.SkillBoundToolRegistry;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.tool.AgentTool;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Skill 管理面：列表、启停、删除。随包内置只读；写操作只碰运行期仓库。
 */
@Service
public class SkillAdminService {

    private final OverlaySkillCatalog catalog;
    private final RuntimeSkillWriter runtimeWriter;
    private final SkillBoundToolRegistry boundTools;
    private final AgentProperties properties;

    public SkillAdminService(
            OverlaySkillCatalog catalog,
            RuntimeSkillWriter runtimeWriter,
            SkillBoundToolRegistry boundTools,
            AgentProperties properties) {
        this.catalog = catalog;
        this.runtimeWriter = runtimeWriter;
        this.boundTools = boundTools;
        this.properties = properties;
    }

    public List<OverlaySkillCatalog.SkillView> list(String tenantId) {
        return catalog.listEffective(tenantOrDefault(tenantId));
    }

    /**
     * 生效 Skill 详情：列表字段 + 完整 SKILL.md + resources。
     * 内容按覆盖合成后的来源仓库读取（runtime 覆盖 bundled）。
     */
    public SkillDetail getDetail(String name, String tenantId) {
        requireSkillName(name);
        OverlaySkillCatalog.SkillView view = catalog.getEffective(name, tenantOrDefault(tenantId));
        if (view == null) {
            throw skillNotFound(name);
        }
        AgentSkill skill = requireEffectiveAgentSkill(name, view.source());
        return new SkillDetail(
                view.name(),
                view.description(),
                view.source(),
                view.enabled(),
                view.metadata(),
                SkillPackageLoader.toSkillMarkdown(skill),
                copyResources(skill.getResources()));
    }

    /** 可写入 Skill requiredTools 的业务绑定工具（非 Agent 内置 toolkit）。 */
    public List<BoundToolView> listBoundTools() {
        List<BoundToolView> out = new ArrayList<>();
        for (Map.Entry<String, AgentTool> entry : boundTools.all().entrySet()) {
            out.add(new BoundToolView(entry.getKey(), boundToolDescription(entry.getValue())));
        }
        return out;
    }

    public record BoundToolView(String name, String description) {
    }

    public record SkillDetail(
            String name,
            String description,
            String source,
            boolean enabled,
            Map<String, Object> metadata,
            String skillMarkdown,
            Map<String, String> resources) {
    }

    public OverlaySkillCatalog.SkillView setEnabled(String name, String tenantId, boolean enabled) {
        requireSkillName(name);
        if (catalog.isBundledName(name) && !runtimeWriter.runtimeExists(name)) {
            throw new VastCortexConflictException(
                    "bundled skill cannot be modified in place; create a runtime overlay with the same name");
        }
        AgentSkill existing = runtimeWriter.requireExisting(name);
        String tenant = existingTenantOrDefault(existing, tenantId);
        Map<String, Object> meta = RuntimeSkillWriter.stampIdentity(
                existing.getMetadata(), existing.getName(), existing.getDescription(), tenant);
        meta.put(SkillMetadata.ENABLED_KEY, enabled);
        AgentSkill updated = AgentSkill.builder()
                .name(existing.getName())
                .description(existing.getDescription())
                .skillContent(existing.getSkillContent())
                .source(existing.getSource())
                .metadata(meta)
                .resources(existing.getResources())
                .build();
        return runtimeWriter.save(updated, tenant);
    }

    public void delete(String name) {
        requireSkillName(name);
        if (!runtimeWriter.runtimeExists(name)) {
            if (catalog.isBundledName(name)) {
                throw new VastCortexConflictException(
                        "bundled skill cannot be deleted; only runtime skills can be removed");
            }
            throw new VastCortexNotFoundException("skill not found in runtime repository: " + name);
        }
        runtimeWriter.delete(name);
    }

    private AgentSkill requireEffectiveAgentSkill(String name, String source) {
        AgentSkillRepository repo = OverlaySkillCatalog.SOURCE_RUNTIME.equals(source)
                ? catalog.runtime()
                : catalog.bundled();
        if (repo == null || !repo.skillExists(name)) {
            throw skillNotFound(name);
        }
        try {
            AgentSkill skill = repo.getSkill(name);
            if (skill != null) {
                return skill;
            }
        } catch (IllegalArgumentException ignored) {
            // repo 已声明存在但读取失败，统一按未找到处理
        }
        throw skillNotFound(name);
    }

    private static void requireSkillName(String name) {
        if (name == null || name.isBlank()) {
            throw new VastCortexBadRequestException("skill name is required");
        }
    }

    private static VastCortexNotFoundException skillNotFound(String name) {
        return new VastCortexNotFoundException("skill not found: " + name);
    }

    private static Map<String, String> copyResources(Map<String, String> resources) {
        return resources == null ? Map.of() : new LinkedHashMap<>(resources);
    }

    private static String boundToolDescription(AgentTool tool) {
        return tool == null || tool.getDescription() == null ? "" : tool.getDescription();
    }

    private String existingTenantOrDefault(AgentSkill existing, String requestTenantId) {
        Map<String, Object> meta = SkillMetadata.normalize(existing.getMetadata());
        Object existingTenant = meta.get(SkillMetadata.TENANT_ID_KEY);
        if (existingTenant != null && !existingTenant.toString().isBlank()) {
            return existingTenant.toString();
        }
        return tenantOrDefault(requestTenantId);
    }

    private String tenantOrDefault(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return properties.getDefaultTenantId();
        }
        return tenantId;
    }
}
