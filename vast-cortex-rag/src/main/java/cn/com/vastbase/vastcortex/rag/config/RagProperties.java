package cn.com.vastbase.vastcortex.rag.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RAG 配置。语料路径默认相对进程 CWD 的 {@code ./knowledge}。
 * <p>
 * {@code vast-cortex.rag.vector.backend} 必填（{@code pgvector} / {@code vastbase}），无 Java 侧缺省值；
 * 未配置 / 空值 / 非法值在启动期 fail-fast（见 {@link RagConfig}）。
 */
@ConfigurationProperties(prefix = "vast-cortex.rag")
public class RagProperties {

    public static final String DEFAULT_KNOWLEDGE_PATH = "./knowledge";
    /** 与 assembly / bootstrap application.yml 缺省一致；过小（如 2）正确规则易挤出前排。 */
    public static final int DEFAULT_RULE_TOP_K = 5;
    public static final int DEFAULT_MANUAL_TOP_K = 3;
    /**
     * 与 yml 缺省一致。设为 {@code 0} 表示不过滤（见 {@link Search#setScoreThreshold}）；
     * 默认 {@code 0.3} 滤纯噪声，勿再抬高——中文规则 + 中英混合 query 余弦相似度普遍偏低。
     */
    public static final double DEFAULT_SCORE_THRESHOLD = 0.3;
    public static final double SCORE_THRESHOLD_MIN = 0.0;
    public static final double SCORE_THRESHOLD_MAX = 1.0;
    public static final boolean DEFAULT_WARM_UP_ON_STARTUP = true;
    /** 规则切块默认参数。{@code minChunkSizeChars} 对应 Spring AI {@code TokenTextSplitter} 第二参，非 overlap。 */
    public static final int DEFAULT_RULE_CHUNK_TOKEN_SIZE = 800;
    public static final int DEFAULT_RULE_MIN_CHUNK_SIZE_CHARS = 80;
    /** 手册独立切块默认参数。{@code minChunkSizeChars} 对应 Spring AI {@code TokenTextSplitter} 第二参，非 overlap。 */
    public static final int DEFAULT_MANUAL_CHUNK_TOKEN_SIZE = 800;
    public static final int DEFAULT_MANUAL_MIN_CHUNK_SIZE_CHARS = 80;
    public static final double DEFAULT_MANUAL_HEADER_FOOTER_MIN_RATIO = 0.5;
    public static final double DEFAULT_MANUAL_TOC_LINE_RATIO_THRESHOLD = 0.4;
    /** ingest 写入向量时每批文档数（VectorStore.add 先整批 embed）；默认 64。 */
    public static final int DEFAULT_EMBED_BATCH_SIZE = 64;
    /**
     * ingest embedding 失败退避：含首次的尝试次数。配置键
     * {@code vast-cortex.rag.ingest.embed-retry-max-attempts}；{@code 1} 关闭额外重试。
     */
    public static final int DEFAULT_EMBED_RETRY_MAX_ATTEMPTS = 4;
    public static final int EMBED_RETRY_MAX_ATTEMPTS_MIN = 1;
    public static final int EMBED_RETRY_MAX_ATTEMPTS_MAX = 8;
    /**
     * ingest embedding 失败后第 n 次重试前等待 {@code 2^(k+n-1)} 秒；k 默认 3（8s、16s、32s…）。
     * 配置键 {@code vast-cortex.rag.ingest.embed-retry-initial-exponent}。
     */
    public static final int DEFAULT_EMBED_RETRY_INITIAL_EXPONENT = 3;
    public static final int EMBED_RETRY_INITIAL_EXPONENT_MIN = 0;
    public static final int EMBED_RETRY_INITIAL_EXPONENT_MAX = 10;

    public static final boolean DEFAULT_EVAL_ENABLED = false;

    /** 配置键 {@code vast-cortex.rag.vector.backend} 的合法取值。 */
    public enum VectorBackend {
        PGVECTOR,
        VASTBASE;

        /**
         * 解析必填 backend；空 / 空白 / 非法值一律抛 {@link IllegalArgumentException}（供启动期 fail-fast）。
         */
        public static VectorBackend parseRequired(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new IllegalArgumentException(
                        "vast-cortex.rag.vector.backend is required (pgvector|vastbase); blank or missing is not allowed");
            }
            String normalized = raw.trim().toLowerCase();
            if ("pgvector".equals(normalized)) {
                return PGVECTOR;
            }
            if ("vastbase".equals(normalized)) {
                return VASTBASE;
            }
            throw new IllegalArgumentException(
                    "vast-cortex.rag.vector.backend illegal value '" + raw
                            + "'; expected pgvector or vastbase");
        }
    }

    private String knowledgePath = DEFAULT_KNOWLEDGE_PATH;
    private final Search search = new Search();
    private final Ingest ingest = new Ingest();
    private final Eval eval = new Eval();
    private final Vector vector = new Vector();
    private final DefaultFilters defaultFilters = new DefaultFilters();

    public String getKnowledgePath() {
        return knowledgePath;
    }

    public void setKnowledgePath(String knowledgePath) {
        this.knowledgePath = knowledgePath;
    }

    public Search getSearch() {
        return search;
    }

    public Ingest getIngest() {
        return ingest;
    }

    public Eval getEval() {
        return eval;
    }

    public Vector getVector() {
        return vector;
    }

    public DefaultFilters getDefaultFilters() {
        return defaultFilters;
    }

    /**
     * 站点级知识检索缺省 filter（可被请求头覆盖）。配置前缀 {@code vast-cortex.rag.default-filters}。
     */
    public static class DefaultFilters {

        private Map<String, String> values = new LinkedHashMap<>();

        public Map<String, String> getValues() {
            return values;
        }

        public void setValues(Map<String, String> values) {
            if (values == null) {
                this.values = new LinkedHashMap<>();
            } else {
                this.values = new LinkedHashMap<>(values);
            }
        }
    }

    /**
     * 向量后端选择。配置前缀 {@code vast-cortex.rag.vector.*}。
     * {@code backend} 无缺省值，须显式配置。
     */
    public static class Vector {
        /** 未绑定前为 null；启动期校验要求非 null。 */
        private VectorBackend backend;

        public VectorBackend getBackend() {
            return backend;
        }

        /** Spring 绑定入口；空串/非法值立即失败。 */
        public void setBackend(String backend) {
            this.backend = VectorBackend.parseRequired(backend);
        }

        /** 单测或编程设置。 */
        public void setBackend(VectorBackend backend) {
            if (backend == null) {
                throw new IllegalArgumentException(
                        "vast-cortex.rag.vector.backend is required (pgvector|vastbase); null is not allowed");
            }
            this.backend = backend;
        }

        /** 启动期调用：未绑定（null）时失败。 */
        public void requireConfigured() {
            if (backend == null) {
                throw new IllegalStateException(
                        "vast-cortex.rag.vector.backend is required (pgvector|vastbase); missing configuration");
            }
        }
    }

    /**
     * 手册检索 eval 开关。配置键 {@code vast-cortex.rag.eval.enabled}；默认 false。
     * 打开时装配 {@link cn.com.vastbase.vastcortex.rag.eval.ManualRetrieveEvalService}、
     * {@link cn.com.vastbase.vastcortex.rag.eval.ManualEvalOnReadyListener}（MANUAL READY 后异步金标）及 Admin HTTP。
     */
    public static class Eval {
        private boolean enabled = DEFAULT_EVAL_ENABLED;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public static class Search {
        private int ruleTopK = DEFAULT_RULE_TOP_K;
        private int manualTopK = DEFAULT_MANUAL_TOP_K;
        /** 向量相似度下限 [0, 1]；0 表示不过滤，由 {@link cn.com.vastbase.vastcortex.rag.vector.search.VectorStoreSearcher} 下推至 SearchRequest。 */
        private double scoreThreshold = DEFAULT_SCORE_THRESHOLD;

        public int getRuleTopK() {
            return ruleTopK;
        }

        public void setRuleTopK(int ruleTopK) {
            this.ruleTopK = ruleTopK;
        }

        public int getManualTopK() {
            return manualTopK;
        }

        public void setManualTopK(int manualTopK) {
            this.manualTopK = manualTopK;
        }

        public double getScoreThreshold() {
            return scoreThreshold;
        }

        public void setScoreThreshold(double scoreThreshold) {
            if (scoreThreshold < SCORE_THRESHOLD_MIN || scoreThreshold > SCORE_THRESHOLD_MAX) {
                throw new IllegalArgumentException(
                        "scoreThreshold must be in [" + SCORE_THRESHOLD_MIN + ", " + SCORE_THRESHOLD_MAX + "]");
            }
            this.scoreThreshold = scoreThreshold;
        }
    }

    public static class Ingest {
        /**
         * 全局：启动后台预热向量索引（rule + manual 共享）
         * */
        private boolean warmUpOnStartup = DEFAULT_WARM_UP_ON_STARTUP;
        /**
         * 向量写入批次大小（rule/manual 共用）。配置键 {@code vast-cortex.rag.ingest.embed-batch-size}。
         */
        private int embedBatchSize = DEFAULT_EMBED_BATCH_SIZE;
        /**
         * ingest embedding 失败时的尝试次数（含首次）。配置键
         * {@code vast-cortex.rag.ingest.embed-retry-max-attempts}。
         */
        private int embedRetryMaxAttempts = DEFAULT_EMBED_RETRY_MAX_ATTEMPTS;
        /**
         * ingest embedding 失败退避的初始间隔指数 k。第 n 次重试前等 {@code 2^(k+n-1)} 秒。
         * 配置键 {@code vast-cortex.rag.ingest.embed-retry-initial-exponent}。
         */
        private int embedRetryInitialExponent = DEFAULT_EMBED_RETRY_INITIAL_EXPONENT;
        private final Rule rule = new Rule();
        private final Manual manual = new Manual();

        public boolean isWarmUpOnStartup() {
            return warmUpOnStartup;
        }

        public void setWarmUpOnStartup(boolean warmUpOnStartup) {
            this.warmUpOnStartup = warmUpOnStartup;
        }

        public int getEmbedBatchSize() {
            return embedBatchSize;
        }

        public void setEmbedBatchSize(int embedBatchSize) {
            if (embedBatchSize < 1) {
                throw new IllegalArgumentException("embedBatchSize must be >= 1");
            }
            this.embedBatchSize = embedBatchSize;
        }

        public int getEmbedRetryMaxAttempts() {
            return embedRetryMaxAttempts;
        }

        public void setEmbedRetryMaxAttempts(int embedRetryMaxAttempts) {
            if (embedRetryMaxAttempts < EMBED_RETRY_MAX_ATTEMPTS_MIN
                    || embedRetryMaxAttempts > EMBED_RETRY_MAX_ATTEMPTS_MAX) {
                throw new IllegalArgumentException(
                        "embedRetryMaxAttempts must be in ["
                                + EMBED_RETRY_MAX_ATTEMPTS_MIN + ", "
                                + EMBED_RETRY_MAX_ATTEMPTS_MAX + "]");
            }
            this.embedRetryMaxAttempts = embedRetryMaxAttempts;
        }

        public int getEmbedRetryInitialExponent() {
            return embedRetryInitialExponent;
        }

        public void setEmbedRetryInitialExponent(int embedRetryInitialExponent) {
            if (embedRetryInitialExponent < EMBED_RETRY_INITIAL_EXPONENT_MIN
                    || embedRetryInitialExponent > EMBED_RETRY_INITIAL_EXPONENT_MAX) {
                throw new IllegalArgumentException(
                        "embedRetryInitialExponent must be in ["
                                + EMBED_RETRY_INITIAL_EXPONENT_MIN + ", "
                                + EMBED_RETRY_INITIAL_EXPONENT_MAX + "]");
            }
            this.embedRetryInitialExponent = embedRetryInitialExponent;
        }

        public Rule getRule() {
            return rule;
        }

        public Manual getManual() {
            return manual;
        }

        /**
         * 规则语料切块参数，仅供 {@link cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleChunker}。配置前缀
         * {@code vast-cortex.rag.ingest.rule.*}。{@code minChunkSizeChars} 对应 Spring AI
         * {@code TokenTextSplitter(int, int, int, int, boolean)} 第二参（标点截断前最小字符数），非 overlap。
         */
        public static class Rule {
            private int chunkTokenSize = DEFAULT_RULE_CHUNK_TOKEN_SIZE;
            private int minChunkSizeChars = DEFAULT_RULE_MIN_CHUNK_SIZE_CHARS;

            public int getChunkTokenSize() {
                return chunkTokenSize;
            }

            public void setChunkTokenSize(int chunkTokenSize) {
                this.chunkTokenSize = chunkTokenSize;
            }

            public int getMinChunkSizeChars() {
                return minChunkSizeChars;
            }

            public void setMinChunkSizeChars(int minChunkSizeChars) {
                this.minChunkSizeChars = minChunkSizeChars;
            }
        }

        /**
         * 手册独立 ingest 参数，仅供 {@link cn.com.vastbase.vastcortex.rag.corpus.bundled.manual.ManualChunker} /
         * {@link cn.com.vastbase.vastcortex.rag.corpus.bundled.manual.ManualTextCleaner}，与规则侧解耦。配置前缀 {@code vast-cortex.rag.ingest.manual.*}。
         * {@code minChunkSizeChars} 对应 Spring AI {@code TokenTextSplitter(int, int, int, int, boolean)} 第二参
         * （标点截断前最小字符数），配置键 {@code min-chunk-size-chars}，非 overlap。
         */
        public static class Manual {
            private int chunkTokenSize = DEFAULT_MANUAL_CHUNK_TOKEN_SIZE;
            private int minChunkSizeChars = DEFAULT_MANUAL_MIN_CHUNK_SIZE_CHARS;
            private double headerFooterMinRatio = DEFAULT_MANUAL_HEADER_FOOTER_MIN_RATIO;
            private double tocLineRatioThreshold = DEFAULT_MANUAL_TOC_LINE_RATIO_THRESHOLD;

            public int getChunkTokenSize() {
                return chunkTokenSize;
            }

            public void setChunkTokenSize(int chunkTokenSize) {
                this.chunkTokenSize = chunkTokenSize;
            }

            public int getMinChunkSizeChars() {
                return minChunkSizeChars;
            }

            public void setMinChunkSizeChars(int minChunkSizeChars) {
                this.minChunkSizeChars = minChunkSizeChars;
            }

            public double getHeaderFooterMinRatio() {
                return headerFooterMinRatio;
            }

            public void setHeaderFooterMinRatio(double headerFooterMinRatio) {
                this.headerFooterMinRatio = headerFooterMinRatio;
            }

            public double getTocLineRatioThreshold() {
                return tocLineRatioThreshold;
            }

            public void setTocLineRatioThreshold(double tocLineRatioThreshold) {
                this.tocLineRatioThreshold = tocLineRatioThreshold;
            }
        }
    }
}
