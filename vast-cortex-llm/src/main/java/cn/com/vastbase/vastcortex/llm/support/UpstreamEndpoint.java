package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import org.apache.commons.lang3.StringUtils;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * 按 {@link PathStyle} 解析上游最终 POST 地址，以及供 OpenAI 兼容 client 使用的 origin + path。
 * 与 OpenAiApi 装配、AgentScope、runtime {@code url}、inference 代理共用。
 */
public final class UpstreamEndpoint {

    public static final String CHAT_PATH_V1 = "/v1/chat/completions";
    public static final String CHAT_PATH_PLAIN = "/chat/completions";
    public static final String EMBEDDINGS_PATH_V1 = "/v1/embeddings";
    public static final String EMBEDDINGS_PATH_PLAIN = "/embeddings";
    public static final String RERANK_PATH_V1 = "/v1/rerank";

    private static final Pattern VERSION_SUFFIX = Pattern.compile("/v\\d+$");

    private UpstreamEndpoint() {
    }

    /**
     * @param origin  RestClient / AgentScope 的 baseUrl（无尾斜杠）
     * @param path    以 {@code /} 开头的 endpoint path
     * @param fullUrl 最终可 POST 的绝对地址
     */
    public record Parts(String origin, String path, String fullUrl) {
    }

    public static Parts forChat(ModelConfig config) {
        return resolve(config, CHAT_PATH_V1, CHAT_PATH_PLAIN);
    }

    public static Parts forEmbedding(ModelConfig config) {
        return resolve(config, EMBEDDINGS_PATH_V1, EMBEDDINGS_PATH_PLAIN);
    }

    public static Parts forRerank(ModelConfig config) {
        // 非 absolute 保持现网固定 /v1/rerank（plain 也不去版本段，避免破坏已登记项）
        return resolve(config, RERANK_PATH_V1, RERANK_PATH_V1);
    }

    /**
     * OCR：按 {@link OcrStyle} 解析。openai → 与 chat auto 相同，baseUrl 为兼容根再拼 completions；
     * multipart → baseUrl 即完整 invoke URL（走 absolute 拆分）。
     */
    public static Parts forOcr(ModelConfig config) {
        if (config == null) {
            throw new VastCortexBadRequestException("model config is required");
        }
        OcrStyle style = config.resolveOcrStyle();
        if (style.isMultipart()) {
            String baseUrl = HttpUtils.trimTrailingSlash(config.getBaseUrl());
            if (StringUtils.isBlank(baseUrl)) {
                throw new VastCortexBadRequestException("baseUrl is required");
            }
            return splitAbsolute(baseUrl);
        }
        // openai：与 forChat(auto) 同规则，不额外做 http(s) 形状硬校验
        return resolve(config, CHAT_PATH_V1, CHAT_PATH_PLAIN);
    }

    /**
     * 按模型类型分派解析；chat / embedding / rerank / ocr 的唯一入口。
     */
    public static Parts forType(ModelConfig config, ModelType type) {
        ModelType resolved = type;
        if (resolved == null && config != null) {
            resolved = config.getModelType();
        }
        if (resolved == null) {
            resolved = ModelType.CHAT;
        }
        if (resolved == ModelType.EMBEDDING) {
            return forEmbedding(config);
        }
        if (resolved == ModelType.RERANK) {
            return forRerank(config);
        }
        if (resolved == ModelType.OCR) {
            return forOcr(config);
        }
        if (resolved == ModelType.CHAT) {
            return forChat(config);
        }
        throw new VastCortexBadRequestException(
                "unsupported modelType for UpstreamEndpoint: " + resolved.configValue());
    }

    /**
     * 写路径校验：absolute pathStyle 或 OCR 时解析一遍完整端点，形状不合法则抛 400。
     */
    public static void validateResolvable(ModelConfig config) {
        if (config == null) {
            return;
        }
        ModelType type = config.getModelType();
        if (type == ModelType.OCR) {
            forOcr(config);
            return;
        }
        PathStyle pathStyle = config.getPathStyle() == null ? PathStyle.AUTO : config.getPathStyle();
        if (!pathStyle.isAbsolute()) {
            return;
        }
        forType(config, type);
    }

    private static Parts resolve(ModelConfig config, String versionedPath, String plainPath) {
        if (config == null) {
            throw new VastCortexBadRequestException("model config is required");
        }
        String baseUrl = HttpUtils.trimTrailingSlash(config.getBaseUrl());
        if (StringUtils.isBlank(baseUrl)) {
            throw new VastCortexBadRequestException("baseUrl is required");
        }
        PathStyle pathStyle = config.getPathStyle() == null ? PathStyle.AUTO : config.getPathStyle();
        if (pathStyle.isAbsolute()) {
            return splitAbsolute(baseUrl);
        }
        String path;
        if (hasVersionSuffix(baseUrl) || pathStyle.isPlain()) {
            path = plainPath;
        } else {
            path = versionedPath;
        }
        String fullUrl = baseUrl + path;
        return new Parts(baseUrl, path, fullUrl);
    }

    private static Parts splitAbsolute(String fullUrl) {
        URI uri = requireHttpAbsoluteUrl(fullUrl, "absolute baseUrl");
        // 裸 origin（如 http://host:8001）视为完整端点打根路径 /
        String rawPath = uri.getRawPath();
        String path = (rawPath == null || rawPath.isBlank()) ? "/" : rawPath;
        if (uri.getRawQuery() != null && !uri.getRawQuery().isBlank()) {
            path = path + "?" + uri.getRawQuery();
        }
        String origin = uri.getScheme() + "://" + uri.getAuthority();
        return new Parts(origin, path, fullUrl);
    }

    private static URI requireHttpAbsoluteUrl(String url, String label) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new VastCortexBadRequestException("invalid " + label);
        }
        String scheme = uri.getScheme();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || uri.getAuthority() == null) {
            throw new VastCortexBadRequestException(label + " must be an absolute http(s) URL");
        }
        return uri;
    }

    private static boolean hasVersionSuffix(String url) {
        if (StringUtils.isEmpty(url)) {
            return false;
        }
        return VERSION_SUFFIX.matcher(url).find();
    }
}
