package cn.com.vastbase.vastcortex.llm.registry;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 启动时把 DB 模型装载到 {@link ModelRegistry}。选用哪一条由系统模型别名决定。
 * <p>
 * 顺序须早于依赖 {@code EmbeddingGateway} 的 RAG ingest（见 {@code VectorIndexIngestor}）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ModelBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ModelBootstrap.class);

    private final ModelRegistry registry;
    private final Map<ModelType, ModelTypeHandler> handlers;
    private final ModelConfigService repository;
    private final ModelConnectionResolver connectionResolver;

    public ModelBootstrap(ModelRegistry registry,
                          List<ModelTypeHandler> handlerList,
                          ModelConfigService repository,
                          ModelConnectionResolver connectionResolver) {
        this.registry = registry;
        this.handlers = ModelTypeHandler.indexByType(handlerList);
        this.repository = repository;
        this.connectionResolver = connectionResolver;
    }

    @Override
    public void run(ApplicationArguments args) {
        int chatCount = 0;
        int embeddingCount = 0;
        for (ModelConfig raw : repository.findAll()) {
            ModelConfig cfg = connectionResolver.attach(raw);
            if (!isUsable(cfg)) {
                log.warn("Skipping model {}: missing base-url.", cfg.getName());
                continue;
            }
            ModelType type = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
            ModelTypeHandler handler = handlers.get(type);
            if (handler == null) {
                log.warn("Skipping model {}: no handler for modelType", cfg.getName());
                continue;
            }
            if (type.isConnectionOnly()) {
                log.warn("Skipping model {}: connection-only type is not loaded into this process.", cfg.getName());
                continue;
            }
            try {
                handler.validate(cfg);
                ModelRuntime runtime = handler.build(cfg);
                registry.register(runtime);
                if (type.isChat()) {
                    chatCount++;
                } else if (type == ModelType.EMBEDDING) {
                    embeddingCount++;
                }
            } catch (RuntimeException e) {
                log.warn("Skipping model {}: {}", cfg.getName(), e.getMessage());
            }
        }
        log.info("Model registry ready: {} chat model(s), {} embedding model(s).",
                chatCount, embeddingCount);
    }

    /** 与 Handler 一致：baseUrl 必填；apiKey 可空（本地 OpenAI 兼容服务等）。 */
    private static boolean isUsable(ModelConfig c) {
        return c.getBaseUrl() != null && !c.getBaseUrl().isBlank();
    }
}
