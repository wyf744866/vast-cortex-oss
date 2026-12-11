package cn.com.vastbase.vastcortex.agent.skill.install;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.skill.admin.RuntimeSkillWriter;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import io.agentscope.core.skill.AgentSkill;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 自定义 Skill 安装：prepare → confirm → runtime 仓库。禁止覆盖 bundled。
 */
@Service
public class SkillInstallService {

    private final SkillPackageLoader packageLoader;
    private final SkillInstallDraftStore draftStore;
    private final OverlaySkillCatalog catalog;
    private final RuntimeSkillWriter runtimeWriter;
    private final AgentProperties properties;

    public SkillInstallService(
            SkillPackageLoader packageLoader,
            SkillInstallDraftStore draftStore,
            OverlaySkillCatalog catalog,
            RuntimeSkillWriter runtimeWriter,
            AgentProperties properties) {
        this.packageLoader = packageLoader;
        this.draftStore = draftStore;
        this.catalog = catalog;
        this.runtimeWriter = runtimeWriter;
        this.properties = properties;
    }

    public PrepareResult prepareUpload(String operatorId, String filename, byte[] bytes) {
        try {
            AgentSkill skill = packageLoader.loadUpload(filename, bytes);
            return prepareLoaded(operatorId, skill);
        } catch (IllegalArgumentException ex) {
            throw new VastCortexBadRequestException(ex.getMessage());
        }
    }

    public PrepareResult prepareCompose(String operatorId, ComposeSpec spec) {
        try {
            String skillMd = SkillMarkdownComposer.compose(
                    spec.name(),
                    spec.description(),
                    spec.body(),
                    spec.schemaVersion(),
                    spec.maxCapability(),
                    spec.requiredTools(),
                    spec.knowledgeCorpora(),
                    spec.enabled());
            AgentSkill skill = packageLoader.loadComposedMarkdown(skillMd);
            return prepareLoaded(operatorId, skill);
        } catch (IllegalArgumentException ex) {
            throw new VastCortexBadRequestException(ex.getMessage());
        }
    }

    public OverlaySkillCatalog.SkillView confirm(
            String operatorId, String draftId, boolean overwrite, String tenantId) {
        return confirm(operatorId, draftId, overwrite, tenantId, null);
    }

    public OverlaySkillCatalog.SkillView confirm(
            String operatorId,
            String draftId,
            boolean overwrite,
            String tenantId,
            String maxCapability) {
        SkillInstallDraftStore.DraftRecord draft = draftStore.requireOwned(draftId, operatorId);
        AgentSkill loaded;
        try {
            loaded = packageLoader.revalidate(draft.skill());
        } catch (IllegalArgumentException ex) {
            throw new VastCortexBadRequestException(ex.getMessage());
        }
        rejectBundledName(loaded.getName());
        if (runtimeWriter.runtimeExists(loaded.getName()) && !overwrite) {
            throw new VastCortexConflictException(
                    "runtime skill already exists: " + loaded.getName()
                            + "; pass overwrite=true to replace");
        }
        String tenant = tenantOrDefault(tenantId);
        // 安装即归属声明：无条件覆写 frontmatter 中的 tenantId，避免脏租户不可见
        Map<String, Object> meta = RuntimeSkillWriter.stampIdentity(
                loaded.getMetadata(), loaded.getName(), loaded.getDescription(), tenant);
        applyMaxCapability(meta, maxCapability);
        AgentSkill stamped = AgentSkill.builder()
                .name(loaded.getName())
                .description(loaded.getDescription())
                .skillContent(loaded.getSkillContent())
                .source(OverlaySkillCatalog.SOURCE_RUNTIME)
                .metadata(meta)
                .resources(loaded.getResources())
                .build();
        // 与 metadata 对齐：落库 SKILL.md 也带上 confirm 选定的 maxCapability
        AgentSkill toSave = AgentSkill.builder()
                .name(stamped.getName())
                .description(stamped.getDescription())
                .skillContent(SkillPackageLoader.toSkillMarkdown(stamped))
                .source(stamped.getSource())
                .metadata(meta)
                .resources(stamped.getResources())
                .build();
        OverlaySkillCatalog.SkillView view = runtimeWriter.save(toSave, tenant);
        draftStore.discard(draftId, operatorId);
        return view;
    }

    private static void applyMaxCapability(Map<String, Object> meta, String maxCapability) {
        if (maxCapability == null || maxCapability.isBlank()) {
            // stampIdentity / normalize 已保证缺省 read
            return;
        }
        String cap = maxCapability.trim();
        if (!"read".equals(cap) && !"write".equals(cap)) {
            throw new VastCortexBadRequestException("maxCapability must be read or write");
        }
        meta.put(SkillMetadata.MAX_CAPABILITY_KEY, cap);
    }

    public void discard(String operatorId, String draftId) {
        draftStore.discard(draftId, operatorId);
    }

    private PrepareResult prepareLoaded(String operatorId, AgentSkill skill) {
        rejectBundledName(skill.getName());
        SkillInstallDraftStore.DraftRecord draft = draftStore.create(operatorId, skill);
        Map<String, Object> meta = SkillMetadata.normalize(skill.getMetadata());
        boolean runtimeExists = runtimeWriter.runtimeExists(skill.getName());
        return new PrepareResult(
                draft.draftId(),
                draft.expiresAtEpochSec(),
                skill.getName(),
                skill.getDescription(),
                skill.getSource(),
                meta,
                SkillMetadata.requiredTools(meta),
                SkillMetadata.knowledgeCorpora(meta),
                SkillMetadata.enabled(meta),
                runtimeExists,
                skill.getResources() == null ? 0 : skill.getResources().size());
    }

    private void rejectBundledName(String name) {
        if (catalog.isBundledName(name)) {
            throw new VastCortexConflictException("cannot cover bundled skill: " + name);
        }
    }

    private String tenantOrDefault(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return properties.getDefaultTenantId();
        }
        return tenantId;
    }

    public record ComposeSpec(
            String name,
            String description,
            String body,
            Integer schemaVersion,
            String maxCapability,
            List<String> requiredTools,
            List<String> knowledgeCorpora,
            Boolean enabled) {
    }

    public record PrepareResult(
            String draftId,
            long expiresAtEpochSec,
            String name,
            String description,
            String packageSource,
            Map<String, Object> metadata,
            List<String> requiredTools,
            List<String> knowledgeCorpora,
            boolean enabled,
            boolean runtimeNameExists,
            int resourceCount) {
    }
}
