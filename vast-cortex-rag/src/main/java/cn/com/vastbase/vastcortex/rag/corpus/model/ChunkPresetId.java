package cn.com.vastbase.vastcortex.rag.corpus.model;

/**
 * MANAGED 语料的产品分块预设。挂在 {@code chunk_policy_params.chunkPresetId}，
 * 不扩展 {@link ChunkPolicyType}。wire 值为小写。
 */
public enum ChunkPresetId {

    /** 通用：与现网 Token 切块一致。 */
    GENERAL("general"),
    /** 分隔符：遇到分隔符必切，过长再按长度切开。 */
    SEPARATOR("separator"),
    /** 问答：前缀、Markdown 表、标题作问。 */
    QA("qa"),
    /** 书籍：按 Markdown 标题层级合并。 */
    BOOK("book"),
    /** 法规：按「第N条」和标题切分。 */
    LAWS("laws"),
    /** 语义：段落向量相似度合并，依赖系统 embedding。 */
    SEMANTIC("semantic");

    private final String wire;

    ChunkPresetId(String wire) {
        this.wire = wire;
    }

    /** API / JSON 中的小写取值。 */
    public String wire() {
        return wire;
    }
}
