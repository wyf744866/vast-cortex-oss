package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.model.BuiltinProviderTemplate;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.ModelAdminService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 按 {@link BuiltinProviderTemplates} 同步内置供应商行：缺则创建；
 * 仅对 {@link BuiltinProviderTemplates#retiredTemplateIds()} 中的退役模板级联删行。
 * 须早于 {@link cn.com.vastbase.vastcortex.llm.registry.ModelBootstrap}。
 * <p>
 * 种子 insert 各自 {@code REQUIRES_NEW}：PG 唯一键冲突会使当前事务 aborted，
 * 必须在独立短事务里 catch + rollback，不能放在外层长事务里吞 {@link DuplicateKeyException}。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BuiltinProviderCatalogSync implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BuiltinProviderCatalogSync.class);

    private final LlmProviderMapper providerMapper;
    private final ModelConfigService modelConfigService;
    private final ModelAdminService modelAdminService;
    private final ConfigRevisionService configRevisionService;
    private final TransactionTemplate requiresNewTx;

    public BuiltinProviderCatalogSync(LlmProviderMapper providerMapper,
                                      ModelConfigService modelConfigService,
                                      ModelAdminService modelAdminService,
                                      ConfigRevisionService configRevisionService,
                                      PlatformTransactionManager transactionManager) {
        this.providerMapper = providerMapper;
        this.modelConfigService = modelConfigService;
        this.modelAdminService = modelAdminService;
        this.configRevisionService = configRevisionService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void run(ApplicationArguments args) {
        sync();
    }

    /**
     * 对当前模板清单补缺创建，并删除退役清单中的内置行（级联清理其下目录模型）。
     * 无外层长事务：各种子 / 各退役删行自管短事务，避免唯一键冲突污染后续语句。
     */
    public void sync() {
        sync(BuiltinProviderTemplates.retiredTemplateIds());
    }

    /**
     * @param retiredTemplateIds 允许级联删除的退役模板 ID（生产取自清单；单测可注入）
     */
    void sync(Set<String> retiredTemplateIds) {
        Set<String> catalogIds = new HashSet<>(BuiltinProviderTemplates.templateIds());
        Set<String> retired = normalizeRetired(retiredTemplateIds);
        int created = 0;
        for (BuiltinProviderTemplate template : BuiltinProviderTemplates.all()) {
            if (createIfAbsent(template)) {
                created++;
            }
        }
        int removed = removeRetiredBuiltins(catalogIds, retired);
        if (created > 0 || removed > 0) {
            configRevisionService.increment();
        }
        log.info("Builtin provider catalog synced: created={}, removed={}, catalogSize={}, retiredSize={}",
                created, removed, catalogIds.size(), retired.size());
    }

    /**
     * 仅补缺，不覆盖已有行的 name / baseUrl。
     * 在 {@code REQUIRES_NEW} 短事务中 insert；撞 uk 则 rollback 本短事务并视为已存在。
     *
     * @return true 若本进程新建了行
     */
    private boolean createIfAbsent(BuiltinProviderTemplate template) {
        Boolean created = requiresNewTx.execute(status -> {
            if (findByTemplateId(template.getTemplateId()) != null) {
                return false;
            }
            Instant now = Instant.now();
            LlmProvider row = new LlmProvider();
            row.setId(template.getTemplateId());
            row.setName(template.getDisplayName());
            row.setBaseUrl(template.getRecommendedBaseUrl());
            row.setTemplateId(template.getTemplateId());
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            try {
                providerMapper.insert(row);
                return true;
            } catch (DuplicateKeyException e) {
                // PG：唯一键冲突后事务已 aborted，必须 rollback 本短事务，不能 commit
                status.setRollbackOnly();
                log.info("Builtin provider already present (concurrent seed): templateId={}",
                        template.getTemplateId());
                return false;
            }
        });
        return Boolean.TRUE.equals(created);
    }

    private int removeRetiredBuiltins(Set<String> catalogIds, Set<String> retired) {
        List<LlmProvider> builtins = providerMapper.selectList(Wrappers.<LlmProvider>lambdaQuery()
                .isNotNull(LlmProvider::getTemplateId));
        int removed = 0;
        for (LlmProvider row : builtins) {
            String normalized = BuiltinProviderTemplates.normalizeId(row.getTemplateId()).orElse(null);
            if (normalized == null) {
                continue;
            }
            if (catalogIds.contains(normalized)) {
                continue;
            }
            if (!retired.contains(normalized)) {
                log.warn("Skip deleting non-catalog builtin provider (not in retired list): "
                                + "providerId={}, templateId={}. "
                                + "Hand-edited or rollback residue; add to retiredTemplateIds to prune.",
                        row.getId(), normalized);
                continue;
            }
            List<ModelConfig> linked = modelConfigService.findByProviderId(row.getId());
            log.warn("Catalog shrink: cascading delete retired builtin provider: "
                            + "providerId={}, templateId={}, linkedModels={}",
                    row.getId(), normalized, linked.size());
            cascadeDeleteProvider(row.getId(), linked);
            removed++;
        }
        return removed;
    }

    /**
     * 清单缩减删行：复用 {@link ModelAdminService#purge}，整段短事务；批末由 sync 统一 bump revision。
     */
    private void cascadeDeleteProvider(String providerId, List<ModelConfig> linked) {
        requiresNewTx.executeWithoutResult(status -> {
            for (ModelConfig model : linked) {
                ModelType type = model.getModelType() == null ? ModelType.CHAT : model.getModelType();
                modelAdminService.purge(model.getId(), type);
            }
            providerMapper.deleteById(providerId);
        });
    }

    private LlmProvider findByTemplateId(String templateId) {
        return providerMapper.selectOne(Wrappers.<LlmProvider>lambdaQuery()
                .eq(LlmProvider::getTemplateId, templateId)
                .last("LIMIT 1"));
    }

    private static Set<String> normalizeRetired(Set<String> retiredTemplateIds) {
        Set<String> retired = new HashSet<>();
        if (retiredTemplateIds == null) {
            return retired;
        }
        for (String id : retiredTemplateIds) {
            BuiltinProviderTemplates.normalizeId(id).ifPresent(retired::add);
        }
        return retired;
    }
}
