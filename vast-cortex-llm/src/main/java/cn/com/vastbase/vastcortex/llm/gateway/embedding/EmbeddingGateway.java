package cn.com.vastbase.vastcortex.llm.gateway.embedding;

import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;

import java.util.Optional;

/**
 * Embedding 运行时网关。进程内 Embedding 走系统模型 {@code embedding}，实时查系统模型指定。
 */
public interface EmbeddingGateway {

    /** 取 embedding 别名当前指定的运行时；未指定或模型不可用时为空。 */
    Optional<EmbeddingRuntime> currentRuntime();
}
