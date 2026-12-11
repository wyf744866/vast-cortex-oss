package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;

/**
 * 不可变运行时快照（sealed）。本进程只构建 chat / embedding；rerank / ocr 只登记连接，不进 registry。
 */
public sealed interface ModelRuntime permits ChatRuntime, EmbeddingRuntime {

    String modelId();

    String name();

    ModelConfig configSnapshot();
}
