package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeFailureKinds;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeWriteSupport;
import cn.com.vastbase.vastcortex.common.utils.IdUtils;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler;
import cn.com.vastbase.vastcortex.llm.handler.OcrModelHandler;
import cn.com.vastbase.vastcortex.llm.handler.RerankModelHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelProbeResult;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.registry.CatalogRuntimeRefresher;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmProviderService;
import cn.com.vastbase.vastcortex.llm.service.ModelAdminService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * {@link ModelAdminService} 默认实现：按 {@link ModelType} 分派 Handler，
 * 校验/落库/注册三段式。选用哪一条模型由系统模型别名决定。
 */
@Service
public class ModelAdminServiceImpl implements ModelAdminService {

    private static final Logger log = LoggerFactory.getLogger(ModelAdminServiceImpl.class);

    private static final String PROVIDER_REQUIRED = "providerId is required";

    private final ModelConfigService repository;
    private final ModelRegistry registry;
    private final Map<ModelType, ModelTypeHandler> handlers;
    private final LlmProviderService providerService;
    private final SystemModelService systemModelService;
    private final ConfigRevisionService configRevisionService;
    private final ModelConnectionResolver connectionResolver;
    private final CatalogRuntimeRefresher runtimeRefresher;
    private final RerankModelHandler rerankModelHandler;
    private final OcrModelHandler ocrModelHandler;

    public ModelAdminServiceImpl(ModelConfigService repository,
                                 ModelRegistry registry,
                                 List<ModelTypeHandler> handlerList,
                                 LlmProviderService providerService,
                                 SystemModelService systemModelService,
                                 ConfigRevisionService configRevisionService,
                                 ModelConnectionResolver connectionResolver,
                                 CatalogRuntimeRefresher runtimeRefresher,
                                 RerankModelHandler rerankModelHandler,
                                 OcrModelHandler ocrModelHandler) {
        this.repository = repository;
        this.registry = registry;
        this.handlers = ModelTypeHandler.indexByType(handlerList);
        this.providerService = providerService;
        this.systemModelService = systemModelService;
        this.configRevisionService = configRevisionService;
        this.connectionResolver = connectionResolver;
        this.runtimeRefresher = runtimeRefresher;
        this.rerankModelHandler = rerankModelHandler;
        this.ocrModelHandler = ocrModelHandler;
    }

    @Override
    public List<ModelConfig> list(ModelType type) {
        return repository.findByModelType(requireType(type));
    }

    @Override
    public ModelConfig get(String id) {
        return requireConfig(id);
    }

    @Override
    public ModelConfig get(String id, ModelType type) {
        return requireOfType(id, type);
    }

    @Override
    @Transactional
    public ModelConfig create(ModelConfig cfg) {
        ModelType type = requireType(cfg.getModelType());
        ModelTypeHandler handler = requireHandler(type);
        bindProvider(cfg);
        handler.validate(connectionResolver.attach(cfg));
        cfg.setId(IdUtils.resolve(cfg.getId(), "modelId"));
        if (repository.existsById(cfg.getId())) {
            throw new VastCortexConflictException("model id already exists: " + cfg.getId());
        }
        repository.save(detachConnection(cfg));
        runtimeRefresher.refresh(cfg);
        configRevisionService.increment();
        log.info("model created: id={}, model_type={}, name={}",
                cfg.getId(), type.configValue(), cfg.getName());
        return cfg;
    }

    @Override
    @Transactional
    public ModelConfig update(ModelConfig cfg) {
        ModelType type = requireType(cfg.getModelType());
        requireOfType(cfg.getId(), type);
        ModelTypeHandler handler = requireHandler(type);
        bindProvider(cfg);
        handler.validate(connectionResolver.attach(cfg));
        repository.save(detachConnection(cfg));
        if (!type.isConnectionOnly()) {
            runtimeRefresher.refresh(cfg);
        }
        configRevisionService.increment();
        log.info("model updated: id={}, model_type={}, name={}",
                cfg.getId(), type.configValue(), cfg.getName());
        return cfg;
    }

    @Override
    @Transactional
    public void delete(String id, ModelType type) {
        purge(id, type);
        configRevisionService.increment();
    }

    @Override
    @Transactional
    public void purge(String id, ModelType type) {
        requireOfType(id, type);
        systemModelService.releaseModel(id);
        repository.deleteById(id);
        registry.unregister(id);
        log.info("model purged: id={}, model_type={}", id, type.configValue());
    }

    @Override
    public ModelProbeResult test(String id, ModelType type) {
        ModelConfig cfg = connectionResolver.attach(requireOfType(id, type));
        ModelTypeHandler handler = requireHandler(type);
        String previousSummary = cfg.getProbeSummary();
        Instant previousLastOkAt = cfg.getLastOkAt();

        // RERANK / OCR：真探针，不走 build/verify；validate 失败也落库
        if (type == ModelType.RERANK || type == ModelType.OCR) {
            ProbeAttempt attempt;
            try {
                if (type == ModelType.RERANK) {
                    attempt = rerankModelHandler.probeConnectivity(cfg);
                } else {
                    attempt = ocrModelHandler.probeConnectivity(cfg);
                }
            } catch (VastCortexException ex) {
                persistProbeFailure(id, previousSummary, previousLastOkAt, ProbeStatus.BAD_RESPONSE,
                        ex.getMessage());
                throw ex;
            }
            ProbeWriteDecision decision = ProbeWriteSupport.decideImmediate(
                    previousSummary, previousLastOkAt, attempt);
            repository.updateProbe(id, decision);
            if (!attempt.isSuccess()) {
                log.info("model {} probe failed: id={}, status={}",
                        type.configValue(), id, decision.getStatus());
                throw new VastCortexException(
                        VastCortexErrorCode.LLM_CONNECTIVITY_FAILED,
                        type.configValue() + " connectivity test failed for model " + id
                                + ": " + attempt.getMessage());
            }
            log.info("model {} probed: id={}", type.configValue(), id);
            return ModelProbeResult.success(decision.getLastProbeAt());
        }

        // chat / embedding：既有 verify，并落库
        try {
            handler.verify(handler.build(cfg));
            ProbeWriteDecision decision = ProbeWriteSupport.decideImmediate(
                    previousSummary, previousLastOkAt, ProbeAttempt.ok(null));
            repository.updateProbe(id, decision);
            log.info("model tested: id={}, model_type={}", id, type.configValue());
            return ModelProbeResult.success(decision.getLastProbeAt());
        } catch (VastCortexException ex) {
            persistProbeFailure(id, previousSummary, previousLastOkAt, ProbeStatus.BAD_RESPONSE,
                    ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            ProbeStatus status = ProbeFailureKinds.statusForUnexpected(ex);
            persistProbeFailure(id, previousSummary, previousLastOkAt, status, ex.getMessage());
            throw ex;
        }
    }

    private void persistProbeFailure(String id,
                                     String previousSummary,
                                     Instant previousLastOkAt,
                                     ProbeStatus status,
                                     String message) {
        ProbeWriteDecision decision = ProbeWriteSupport.decideImmediate(
                previousSummary,
                previousLastOkAt,
                ProbeAttempt.failure(status, message));
        repository.updateProbe(id, decision);
    }

    private ModelConfig requireConfig(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new VastCortexNotFoundException("model not found: " + id));
    }

    private ModelConfig requireOfType(String id, ModelType expected) {
        ModelConfig cfg = requireConfig(id);
        ModelType actual = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        ModelType want = requireType(expected);
        if (actual != want) {
            throw new VastCortexNotFoundException(
                    "model not found as " + want.configValue() + ": " + id);
        }
        return cfg;
    }

    private ModelTypeHandler requireHandler(ModelType type) {
        ModelTypeHandler handler = handlers.get(type);
        if (handler == null) {
            throw new VastCortexBadRequestException(
                    "no handler for modelType=" + type.configValue());
        }
        return handler;
    }

    private void bindProvider(ModelConfig cfg) {
        if (cfg.getProviderId() == null || cfg.getProviderId().isBlank()) {
            throw new VastCortexBadRequestException(PROVIDER_REQUIRED);
        }
        providerService.require(cfg.getProviderId());
    }

    /**
     * 落库不复制供应商地址；模型独立密钥保留。空白密钥归一成 null，表示回落供应商。
     */
    private static ModelConfig detachConnection(ModelConfig cfg) {
        ModelConfig stored = cfg.copy();
        stored.setBaseUrl(null);
        String apiKey = stored.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            stored.setApiKey(null);
        }
        return stored;
    }

    private static ModelType requireType(ModelType type) {
        if (type == null) {
            throw new VastCortexBadRequestException("modelType is required");
        }
        return type;
    }
}
