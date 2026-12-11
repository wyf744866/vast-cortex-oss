package cn.com.vastbase.vastcortex.rag.corpus.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusRegistryConstants;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 场景知识库标识（小写 snake）。与 {@code rag_index_meta.id}、向量表 {@code rag_vector_store_{key}} 对齐。
 * BUNDLED 内置键见 {@link cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys}；MANAGED 库由管理面创建。
 */
public final class CorpusKey implements Comparable<CorpusKey> {

    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z][a-z0-9_]*");

    private static final String VECTOR_TABLE_PREFIX = "rag_vector_store_";

    private final String value;

    private CorpusKey(String value) {
        this.value = value;
    }

    public static CorpusKey of(String raw) {
        if (raw == null) {
            throw new VastCortexBadRequestException("corpus key is required");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new VastCortexBadRequestException("corpus key is required");
        }
        if (trimmed.length() > CorpusRegistryConstants.CORPUS_KEY_MAX_LENGTH) {
            throw new VastCortexBadRequestException(
                    "corpus key exceeds max length " + CorpusRegistryConstants.CORPUS_KEY_MAX_LENGTH);
        }
        if (!KEY_PATTERN.matcher(trimmed).matches()) {
            throw new VastCortexBadRequestException(
                    "corpus key must match [a-z][a-z0-9_]*: " + trimmed);
        }
        return new CorpusKey(trimmed);
    }

    public String value() {
        return value;
    }

    /** {@code rag_index_meta} 行键，与 {@link #value()} 相同。 */
    public String metaKey() {
        return value;
    }

    public String vectorTableName() {
        return VECTOR_TABLE_PREFIX + value;
    }

    public String nextTableName() {
        return vectorTableName() + "_next";
    }

    public String bakTableName() {
        return vectorTableName() + "_bak";
    }

    public static String vectorIndexName(String tableName) {
        return tableName + "_index";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CorpusKey other)) {
            return false;
        }
        return value.equals(other.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value);
    }

    @Override
    public int compareTo(CorpusKey other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
