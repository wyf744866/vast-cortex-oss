package cn.com.vastbase.vastcortex.rag.integration;

import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手册检索 Tool。版本在构造时绑定，供 Step4 per-request 实例使用（非 Spring 单例 Bean）。
 */
public class HandbookSearchTool {

    private static final Logger log = LoggerFactory.getLogger(HandbookSearchTool.class);

    /** 从版本文本中抽取首个数字版本串（如 {@code v3.0.10}、{@code Vastbase 3.0.10}）。 */
    private static final Pattern VERSION_TEXT_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)*");

    /** 版本号分段编码进制：把多段版本压成单一数值比距离时，每段占的进制宽度。 */
    private static final long VERSION_SEGMENT_BASE = 1000L;

    private final KnowledgeRetrieve knowledgeRetrieve;
    private final String targetDbVersion;
    /** 本对象（每对象新实例）内被 Step4 ReAct 调用的次数；转换侧在 Step4 结束后读取。 */
    private final AtomicInteger callCount = new AtomicInteger();

    public HandbookSearchTool(KnowledgeRetrieve knowledgeRetrieve, String targetDbVersion) {
        this.knowledgeRetrieve = knowledgeRetrieve;
        this.targetDbVersion = targetDbVersion == null ? "" : targetDbVersion;
    }

    /** 实例检索；Step4 ReAct 经 {@code ConvertHandbookToolAdapter} 委托本方法。 */
    public String searchVastbaseManual(String query) {
        callCount.incrementAndGet();
        RetrievalHit hit = search(knowledgeRetrieve, query, targetDbVersion);
        if (hit == null || !hit.isHit()) {
            return "[" + query + "] 语法手册未命中，请使用自身知识判断。";
        }
        return "[" + query + "] 语法手册命中 " + hit.hitCount() + " 条:\n" + hit.content();
    }

    /** ReAct 会话内本工具被调用的次数（含未命中）。 */
    public int getCallCount() {
        return callCount.get();
    }

    /**
     * 手册检索统一入口：只按一个有效版本查一次。
     * <p>
     * 有效版本由 {@link #resolveEffectiveVersion(String)} 兜底解析——空版本取最新入库版，
     * 清单外版本取数值距离最近的入库版——避免空版本分路多查、错版本等值过滤恒未命中。
     * 发生了兜底替换时，命中正文以 {@code [有效版本]} 打头标注，方便上层（Step3.5 / Step4）
     * 知道这份手册的实际版本出处，而不是请求里那个查不到的版本。
     */
    public static RetrievalHit search(KnowledgeRetrieve knowledgeRetrieve, String text, String targetVersion) {
        String requested = targetVersion == null ? "" : targetVersion.trim();
        String effective = resolveEffectiveVersion(requested);
        RetrievalHit hit = searchOne(knowledgeRetrieve, text, effective);
        if (effective.equals(requested)) {
            return hit;
        }
        log.info("manual search version fallback: requested={}, effective={}",
                requested.isBlank() ? "<blank>" : requested, effective);
        if (!hit.isHit()) {
            return hit;
        }
        return RetrievalHit.of(hit.hitCount(), "[" + effective + "]\n" + hit.content());
    }

    /**
     * 把请求版本解析为可实际检索的入库版本：
     * 精确命中清单则原样用；为空、空白或抽不出数字版本时回落最新入库版；
     * 其余按版本号数值距离取最近的入库版（等距时取先遇到的较低版本，不拿更新的手册冒充）。
     */
    public static String resolveEffectiveVersion(String targetVersion) {
        String latest = latestIngestedVersion();
        if (targetVersion == null || targetVersion.isBlank()) {
            return latest;
        }
        String requested = targetVersion.trim();
        if (BundledCorpusKeys.MANUAL_VERSIONS.contains(requested)) {
            return requested;
        }
        long[] requestedParts = parseVersionParts(requested);
        if (requestedParts == null) {
            return latest;
        }
        String nearest = latest;
        BigInteger nearestDistance = null;
        for (String candidate : BundledCorpusKeys.MANUAL_VERSIONS) {
            long[] candidateParts = parseVersionParts(candidate);
            if (candidateParts == null) {
                continue;
            }
            BigInteger distance = versionDistance(requestedParts, candidateParts);
            if (nearestDistance == null || distance.compareTo(nearestDistance) < 0) {
                nearest = candidate;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** 已入库版本中的最新版（按版本号逐段比较，不假设清单天然有序）。 */
    private static String latestIngestedVersion() {
        String latest = BundledCorpusKeys.MANUAL_VERSIONS.get(0);
        for (String candidate : BundledCorpusKeys.MANUAL_VERSIONS) {
            long[] candidateParts = parseVersionParts(candidate);
            long[] latestParts = parseVersionParts(latest);
            if (candidateParts != null && latestParts != null
                    && compareVersionParts(candidateParts, latestParts) > 0) {
                latest = candidate;
            }
        }
        return latest;
    }

    /** 从任意版本文本里抽首个数字版本并拆段；抽不出或分段非法时返回 null。 */
    private static long[] parseVersionParts(String versionText) {
        if (versionText == null) {
            return null;
        }
        Matcher matcher = VERSION_TEXT_PATTERN.matcher(versionText);
        if (!matcher.find()) {
            return null;
        }
        String[] segments = matcher.group().split("\\.");
        long[] parts = new long[segments.length];
        for (int i = 0; i < segments.length; i++) {
            try {
                parts[i] = Long.parseLong(segments[i]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return parts;
    }

    /** 逐段比较版本号（短的一方尾部补 0）：正数表示 left 更新。 */
    private static int compareVersionParts(long[] left, long[] right) {
        int length = Math.max(left.length, right.length);
        for (int i = 0; i < length; i++) {
            long leftSegment = i < left.length ? left[i] : 0L;
            long rightSegment = i < right.length ? right[i] : 0L;
            if (leftSegment != rightSegment) {
                return leftSegment < rightSegment ? -1 : 1;
            }
        }
        return 0;
    }

    /** 两版本号的数值距离：各段按 {@link #VERSION_SEGMENT_BASE} 进制压成单值后取差的绝对值。 */
    private static BigInteger versionDistance(long[] left, long[] right) {
        int length = Math.max(left.length, right.length);
        BigInteger leftValue = encodeVersionParts(left, length);
        BigInteger rightValue = encodeVersionParts(right, length);
        return leftValue.subtract(rightValue).abs();
    }

    private static BigInteger encodeVersionParts(long[] parts, int length) {
        BigInteger base = BigInteger.valueOf(VERSION_SEGMENT_BASE);
        BigInteger value = BigInteger.ZERO;
        for (int i = 0; i < length; i++) {
            long segment = i < parts.length ? parts[i] : 0L;
            value = value.multiply(base).add(BigInteger.valueOf(segment));
        }
        return value;
    }

    private static RetrievalHit searchOne(KnowledgeRetrieve knowledgeRetrieve, String text, String version) {
        // version 已由 resolveEffectiveVersion 保证落在入库清单内，直接带 filter 查即可，
        // 不再走 CONVERT_MANUAL 的缺版本拦截（那条校验在本入口永远为 false，属死分支；
        // 策略本身仍供手册 eval 等严格调用方使用，不在此处重复设岗）
        Map<String, String> filters = new HashMap<>();
        filters.put("target_version", version);
        RetrievalHit hit = knowledgeRetrieve.search(
                new KnowledgeQuery(BundledCorpusKeys.MANUAL, text, filters));
        if (hit == null) {
            return RetrievalHit.miss();
        }
        return hit;
    }
}
