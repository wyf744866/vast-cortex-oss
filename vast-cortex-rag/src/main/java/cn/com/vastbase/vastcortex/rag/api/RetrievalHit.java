package cn.com.vastbase.vastcortex.rag.api;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 单个关键字的检索结果：命中条数 + 拼接内容 + 来源；未命中时 hitCount 为 0、content 为空、source 为 NONE。
 */
public record RetrievalHit(int hitCount, String content, RetrievalSource source) {

    /** 拼入 content 的块数上限（规则 / 手册共用）。 */
    public static final int DEFAULT_CONTENT_JOIN_MAX = 8;

    /** 块之间的拼接分隔符（与 {@link #ofBlocks} / {@link #blocks()} 一致）。 */
    public static final String BLOCK_SEP = "\n\n---\n\n";

    private static final Pattern BLOCK_SEP_PATTERN = Pattern.compile(Pattern.quote(BLOCK_SEP));

    public static RetrievalHit miss() {
        return new RetrievalHit(0, "", RetrievalSource.NONE);
    }

    /** 兼容旧调用：有内容时默认 {@link RetrievalSource#VECTOR}。 */
    public static RetrievalHit of(int hitCount, String content) {
        if (hitCount <= 0 || content == null || content.isBlank()) {
            return miss();
        }
        return new RetrievalHit(hitCount, content, RetrievalSource.VECTOR);
    }

    public static RetrievalHit ofBlocks(List<String> blocks, int maxBlocks) {
        return ofBlocks(blocks, maxBlocks, RetrievalSource.VECTOR);
    }

    /**
     * 将文本块拼成命中结果：跳过 null/空白，按 {@code maxBlocks} 截断，
     * {@code hitCount} 为实际拼入块数；无有效块或 {@code maxBlocks <= 0} 时返回 {@link #miss()}。
     */
    public static RetrievalHit ofBlocks(List<String> blocks, int maxBlocks, RetrievalSource source) {
        if (blocks == null || blocks.isEmpty() || maxBlocks <= 0) {
            return miss();
        }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            if (n >= maxBlocks) {
                break;
            }
            if (n > 0) {
                sb.append(BLOCK_SEP);
            }
            sb.append(block);
            n++;
        }
        if (n == 0) {
            return miss();
        }
        RetrievalSource effectiveSource = source == null ? RetrievalSource.VECTOR : source;
        return new RetrievalHit(n, sb.toString(), effectiveSource);
    }

    /**
     * 按 {@link #BLOCK_SEP} 拆回文本块（与 {@link #ofBlocks} 互逆）；空白段跳过。
     * 未命中或 content 为空时返回空列表。
     */
    public List<String> blocks() {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        String[] parts = BLOCK_SEP_PATTERN.split(content, -1);
        List<String> out = new ArrayList<>();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            out.add(part);
        }
        return out;
    }

    public boolean isHit() {
        return hitCount > 0;
    }
}
