package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.api.OpenAiApi;

import java.lang.reflect.Method;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code AbstractOpenAiModelHandler#buildOpenAiApi} 的 endpoint 路径策略：
 * AUTO 默认拼 /v1；末尾自带版本段或 PLAIN（自部署无版本前缀）时不拼。
 * 路径 getter 为包私有，经反射读取。
 */
class OpenAiApiPathStyleTest {

    private static OpenAiApi buildApi(String baseUrl, PathStyle pathStyle) {
        LlmProperties props = new LlmProperties();
        props.setConnectTimeout(Duration.ofSeconds(1));
        props.setReadTimeout(Duration.ofSeconds(1));
        ChatModelHandler handler = new ChatModelHandler(props);
        ModelConfig config = new ModelConfig(
                "m1", "m1", ModelType.CHAT, baseUrl, "key", "model", 0.0d, null);
        config.setPathStyle(pathStyle);
        return handler.buildOpenAiApi(config);
    }

    private static String completionsPath(OpenAiApi api) {
        return path(api, "getCompletionsPath");
    }

    private static String embeddingsPath(OpenAiApi api) {
        return path(api, "getEmbeddingsPath");
    }

    private static String path(OpenAiApi api, String getter) {
        try {
            Method m = OpenAiApi.class.getDeclaredMethod(getter);
            m.setAccessible(true);
            return (String) m.invoke(api);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void autoWithBareBaseUrlKeepsDefaultV1Path() {
        OpenAiApi api = buildApi("https://api.deepseek.com", PathStyle.AUTO);
        assertEquals("/v1/chat/completions", completionsPath(api));
        assertEquals("/v1/embeddings", embeddingsPath(api));
    }

    @Test
    void autoWithTrailingVersionSegmentDropsV1() {
        OpenAiApi api = buildApi("https://open.bigmodel.cn/api/paas/v4", PathStyle.AUTO);
        assertEquals("/chat/completions", completionsPath(api));
        assertEquals("/embeddings", embeddingsPath(api));
    }

    @Test
    void plainWithBareBaseUrlDropsV1() {
        OpenAiApi api = buildApi("http://10.0.0.8:8080", PathStyle.PLAIN);
        assertEquals("/chat/completions", completionsPath(api));
        assertEquals("/embeddings", embeddingsPath(api));
    }

    @Test
    void plainWithTrailingVersionSegmentStillDropsV1() {
        OpenAiApi api = buildApi("https://gw.internal/api/v3", PathStyle.PLAIN);
        assertEquals("/chat/completions", completionsPath(api));
    }

    @Test
    void trailingSlashIsNormalizedBeforeMatch() {
        OpenAiApi api = buildApi("https://gw.internal/api/v3/", PathStyle.AUTO);
        assertEquals("/chat/completions", completionsPath(api));
    }

    @Test
    void parseStrictRejectsUnknownStyle() {
        assertThrows(VastCortexBadRequestException.class, () -> PathStyle.parseStrict("plian"));
    }

    @Test
    void parseStrictBlankNormalizesToAuto() {
        assertEquals(PathStyle.AUTO, PathStyle.parseStrict(null));
        assertEquals(PathStyle.AUTO, PathStyle.parseStrict(" "));
    }

    @Test
    void parseStrictAcceptsAbsolute() {
        assertEquals(PathStyle.ABSOLUTE, PathStyle.parseStrict("absolute"));
    }

    @Test
    void absoluteEmbeddingUsesCustomPath() {
        OpenAiApi api = buildEmbeddingApi("http://172.16.107.21:8001/v1/conmon-embeddings", PathStyle.ABSOLUTE);
        assertEquals("http://172.16.107.21:8001", path(api, "getBaseUrl"));
        assertEquals("/v1/conmon-embeddings", embeddingsPath(api));
    }

    private static OpenAiApi buildEmbeddingApi(String baseUrl, PathStyle pathStyle) {
        LlmProperties props = new LlmProperties();
        props.setConnectTimeout(Duration.ofSeconds(1));
        props.setReadTimeout(Duration.ofSeconds(1));
        EmbeddingModelHandler handler = new EmbeddingModelHandler(props);
        ModelConfig config = new ModelConfig(
                "e1", "e1", ModelType.EMBEDDING, baseUrl, "key", "model", null, null);
        config.setPathStyle(pathStyle);
        return handler.buildOpenAiApi(config);
    }
}
