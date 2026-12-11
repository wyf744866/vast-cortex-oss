package cn.com.vastbase.vastcortex.llm.registry;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.handler.ModelTypeHandler;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 供应商凭证变更后，把进程内对话运行时按最新连接重建。
 */
@Component
public class CatalogRuntimeRefresher {

    private final ModelConfigService repository;
    private final ModelRegistry registry;
    private final ModelConnectionResolver connectionResolver;
    private final Map<ModelType, ModelTypeHandler> handlers;

    public CatalogRuntimeRefresher(ModelConfigService repository,
                                   ModelRegistry registry,
                                   ModelConnectionResolver connectionResolver,
                                   List<ModelTypeHandler> handlerList) {
        this.repository = repository;
        this.registry = registry;
        this.connectionResolver = connectionResolver;
        this.handlers = ModelTypeHandler.indexByType(handlerList);
    }

    public void refresh(ModelConfig raw) {
        if (raw == null || raw.getId() == null || raw.getId().isBlank()) {
            return;
        }
        ModelType type = raw.getModelType() == null ? ModelType.CHAT : raw.getModelType();
        if (type.isConnectionOnly()) {
            return;
        }
        if (!raw.isEnabled()) {
            registry.unregister(raw.getId());
            return;
        }
        ModelConfig ready = connectionResolver.attach(raw);
        ModelTypeHandler handler = handlers.get(type);
        if (handler == null) {
            return;
        }
        handler.validate(ready);
        registry.register(handler.build(ready));
    }

    public void refreshProvider(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            return;
        }
        List<ModelConfig> rows = repository.findByProviderId(providerId);
        for (ModelConfig row : rows) {
            refresh(row);
        }
    }
}
