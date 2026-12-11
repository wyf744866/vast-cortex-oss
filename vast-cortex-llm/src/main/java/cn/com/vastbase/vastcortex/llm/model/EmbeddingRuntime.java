package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import org.springframework.ai.embedding.EmbeddingModel;

/**
 * 不可变 Embedding 运行时快照。
 */
public record EmbeddingRuntime(
        String modelId,
        String name,
        EmbeddingModel embeddingModel,
        ModelConfig configSnapshot,
        Integer dimensions) implements ModelRuntime {
}
