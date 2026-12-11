package cn.com.vastbase.vastcortex.rag.corpus.model;

import java.util.Objects;

/**
 * 切块策略：{@link ChunkPolicyType} 决定 ingest 管线分派；{@code paramsJson} 仅部分类型使用（如 GENERIC_TOKEN 可调 token 参数）。
 * 变更后管理面 PATCH 会置 {@link CorpusDefinition#indexStale()}，须显式 rebuild。
 */
public record ChunkPolicy(ChunkPolicyType type, String paramsJson) {

    public ChunkPolicy {
        Objects.requireNonNull(type, "type");
    }

    public static ChunkPolicy of(ChunkPolicyType type) {
        return new ChunkPolicy(type, null);
    }
}
