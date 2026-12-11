package cn.com.vastbase.vastcortex.rag.corpus.model;

/**
 * 语料库来源：决定生命周期与删除策略。
 * <ul>
 *   <li>{@link #BUNDLED} — 随安装包交付（如 rule/manual），不可 DELETE，可 import + rebuild</li>
 *   <li>{@link #MANAGED} — 运行期创建的场景库，可删库、删目录、DROP 向量表</li>
 * </ul>
 */
public enum CorpusOrigin {
    BUNDLED,
    MANAGED;

    public static CorpusOrigin fromPersisted(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("corpus origin is required");
        }
        return CorpusOrigin.valueOf(raw.trim().toUpperCase());
    }
}
