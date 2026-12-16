package cn.com.vastbase.vastcortex.rag.corpus.model;

import java.util.List;

/**
 * 六套分块预设的展示目录，供管理 API 与控制台下拉使用。
 */
public final class ChunkPresetCatalog {

    private ChunkPresetCatalog() {
    }

    public static List<ChunkPresetEntry> list() {
        return List.of(
                entry(ChunkPresetId.GENERAL, "通用", "按 token 长度切分，适合大多数文档。"),
                entry(ChunkPresetId.SEPARATOR, "分隔符", "遇到空行必切，单段过长再按长度切开。"),
                entry(ChunkPresetId.QA, "问答", "识别问答前缀、Markdown 问答表，以及标题下的正文。"),
                entry(ChunkPresetId.BOOK, "书籍", "按 Markdown 标题层级合并小节，不跨章节硬并。"),
                entry(ChunkPresetId.LAWS, "法规", "按「第N条」和标题切分，过长再截断。"),
                entry(ChunkPresetId.SEMANTIC, "语义", "按段落向量相似度合并，需要系统 Embedding。"));
    }

    private static ChunkPresetEntry entry(ChunkPresetId id, String displayName, String description) {
        return new ChunkPresetEntry(id.wire(), displayName, description);
    }
}
