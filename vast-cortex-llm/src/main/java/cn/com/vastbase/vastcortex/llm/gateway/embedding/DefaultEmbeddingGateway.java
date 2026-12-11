package cn.com.vastbase.vastcortex.llm.gateway.embedding;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 进程内 Embedding 走系统模型 {@code embedding}，与对话网关一样实时查系统模型指定。
 */
@Component
public class DefaultEmbeddingGateway implements EmbeddingGateway {

    private final ModelRegistry registry;
    private final SystemModelService systemModelService;

    public DefaultEmbeddingGateway(ModelRegistry registry, SystemModelService systemModelService) {
        this.registry = registry;
        this.systemModelService = systemModelService;
    }

    @Override
    public Optional<EmbeddingRuntime> currentRuntime() {
        return Optional.ofNullable(resolve());
    }

    private EmbeddingRuntime resolve() {
        Optional<ModelConfig> assignedOpt = systemModelService.assigned(SystemModelAliases.EMBEDDING);
        if (assignedOpt.isEmpty()) {
            return null;
        }
        ModelConfig assigned = assignedOpt.get();
        if (!assigned.isEnabled()) {
            return null;
        }
        ModelRuntime found = registry.findById(assigned.getId());
        if (found instanceof EmbeddingRuntime embedding) {
            return embedding;
        }
        return null;
    }
}
