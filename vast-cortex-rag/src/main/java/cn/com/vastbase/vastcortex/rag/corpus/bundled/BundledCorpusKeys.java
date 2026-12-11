package cn.com.vastbase.vastcortex.rag.corpus.bundled;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.List;

/**
 * BUNDLED 场景库键与目录别名，与现网 {@code rag_vector_store_rule/manual} 及 {@code rag_index_meta} 行兼容。
 */
public final class BundledCorpusKeys {

    public static final CorpusKey RULE = CorpusKey.of("rule");

    public static final CorpusKey MANUAL = CorpusKey.of("manual");

    /** BUNDLED rule 在 {@code knowledge/} 下的子目录名（key {@code rule} 与目录名不一致，历史路径）。 */
    public static final String RULE_DIRECTORY = "convert-rule";

    /** BUNDLED manual 在 {@code knowledge/} 下的子目录名。 */
    public static final String MANUAL_DIRECTORY = "manual";

    /**
     * 已入库手册版本，与 {@code knowledge/manual} 下的版本目录一致。
     * 检索有效版本以此清单为全集：请求版本不在清单内时就近回落到其中之一
     * （解析见 {@code HandbookSearchTool.resolveEffectiveVersion}）；增删手册目录时同步修改。
     */
    public static final List<String> MANUAL_VERSIONS = List.of("2.2.15", "3.0.8", "3.0.9");

    private BundledCorpusKeys() {
    }

    public static String directoryName(CorpusKey key) {
        if (RULE.equals(key)) {
            return RULE_DIRECTORY;
        }
        if (MANUAL.equals(key)) {
            return MANUAL_DIRECTORY;
        }
        throw new IllegalArgumentException("Unknown bundled corpus key: " + key);
    }
}
