package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import cn.com.vastbase.vastcortex.llm.model.ChatDialect;
import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import io.agentscope.core.formatter.Formatter;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ModelContextWindows;
import io.agentscope.core.model.transport.HttpTransportConfig;
import io.agentscope.core.model.transport.OkHttpTransport;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.extensions.model.openai.compat.deepseek.DeepSeekFormatter;
import io.agentscope.extensions.model.openai.compat.glm.GLMFormatter;
import io.agentscope.extensions.model.openai.compat.kimi.KimiFormatter;
import io.agentscope.extensions.model.openai.compat.minimax.MiniMaxFormatter;
import io.agentscope.extensions.model.openai.formatter.OpenAIChatFormatter;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.IntSupplier;

/**
 * 从 {@link ChatGateway} 构建 AgentScope {@link Model}（convert / agent 共用单点）。
 * 未指定选择时对应系统模型 {@code default}；指定目录 id 时按槽缓存。
 * 缓存失效是 pull：每次取用比对 {@code modelId + 影响请求的配置指纹}。
 * 会话输出预算经 {@code maxTokens} 参数注入（{@code <=0} 不设）；convert 可传 0，由调用方
 * {@link GenerateOptions} 覆盖。
 */
@Component
public class AgentScopeModelFactory {

    static final String UNCONFIGURED_MODEL_NAME = "unconfigured";

    private static final String DEFAULT_SLOT = "default";

    static final int MODEL_CACHE_MAX_SLOTS = 16;

    private final ChatGateway chatGateway;
    private final LlmProperties llmProperties;
    private final ConcurrentHashMap<String, CachedModel> cache = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<String> slotOrder = new ConcurrentLinkedDeque<>();

    public AgentScopeModelFactory(ChatGateway chatGateway, LlmProperties llmProperties) {
        this.chatGateway = chatGateway;
        this.llmProperties = llmProperties;
    }

    /** 取用系统模型 default；模型级 maxTokens 不设（由调用方 options 覆盖）。 */
    public Model resolve() {
        return resolve(ChatModelSelection.SYSTEM_DEFAULT, 0);
    }

    /** 按选择取用；模型级 maxTokens 不设。 */
    public Model resolve(ChatModelSelection selection) {
        return resolve(selection, 0);
    }

    /**
     * 按选择取用；{@code maxTokens>0} 时写入模型默认 {@link GenerateOptions}（会话预算）。
     * 进行中的调用应持有返回值，不要在流式过程中再次 resolve。
     */
    public Model resolve(ChatModelSelection selection, int maxTokens) {
        ChatModelSelection safe = selection == null ? ChatModelSelection.SYSTEM_DEFAULT : selection;
        Optional<ChatRuntime> runtimeOpt;
        if (safe.isSystemDefault()) {
            runtimeOpt = chatGateway.currentRuntime();
        } else {
            runtimeOpt = chatGateway.runtimeFor(safe);
        }
        if (runtimeOpt.isEmpty()) {
            throw new VastCortexLLMUnavailableException();
        }
        ChatRuntime runtime = runtimeOpt.get();
        String cacheKey = cacheKey(runtime.configSnapshot(), maxTokens);
        String slot = slotKey(safe) + ":" + maxTokens;
        CachedModel cached = cache.get(slot);
        if (cached != null && cacheKey.equals(cached.key())) {
            return cached.model();
        }
        Model built = build(runtime, maxTokens);
        putSlot(slot, new CachedModel(cacheKey, built));
        return built;
    }

    /**
     * 热切换包装：每次 stream 入口按 Reactor Context 解析 selection，再带上
     * {@code maxTokensSupplier} 当前值 resolve。
     */
    public Model hotSwapModel(IntSupplier maxTokensSupplier) {
        IntSupplier safe = maxTokensSupplier == null ? () -> 0 : maxTokensSupplier;
        return new HotSwapModelWrapper(this, safe);
    }

    String currentModelName() {
        Optional<ChatRuntime> runtimeOpt = chatGateway.currentRuntime();
        if (runtimeOpt.isEmpty()) {
            return UNCONFIGURED_MODEL_NAME;
        }
        String name = runtimeOpt.get().configSnapshot().getModel();
        if (name == null || name.isBlank()) {
            return UNCONFIGURED_MODEL_NAME;
        }
        return name;
    }

    /**
     * 系统 {@code default} 对应底层模型的上下文窗口；不可用时返回 {@code 0}。
     * 与 {@link #currentModelName()} 同级取舍：无调用上下文时不解析会话选定模型。
     */
    int currentContextWindowSize() {
        try {
            return resolve(ChatModelSelection.SYSTEM_DEFAULT, 0).getContextWindowSize();
        } catch (VastCortexLLMUnavailableException ex) {
            return 0;
        }
    }

    private void putSlot(String slot, CachedModel cached) {
        CachedModel previous = cache.put(slot, cached);
        if (previous == null) {
            slotOrder.addLast(slot);
        }
        while (cache.size() > MODEL_CACHE_MAX_SLOTS) {
            String oldest = slotOrder.pollFirst();
            if (oldest == null) {
                break;
            }
            if (oldest.equals(slot)) {
                slotOrder.addFirst(oldest);
                break;
            }
            cache.remove(oldest);
        }
    }

    static String slotKey(ChatModelSelection selection) {
        if (selection == null || selection.isSystemDefault()) {
            return DEFAULT_SLOT;
        }
        String id = selection.modelId();
        if (id == null || id.isBlank()) {
            return DEFAULT_SLOT;
        }
        return id.trim();
    }

    private Model build(ChatRuntime runtime, int maxTokens) {
        ModelConfig snapshot = runtime.configSnapshot();
        UpstreamEndpoint.Parts endpoint = UpstreamEndpoint.forChat(snapshot);
        // 非流式：OkHttp readTimeout = 整次生成硬顶（默认 30m，见 LlmProperties.readTimeout）。
        // responseTimeout 当前未被 OkHttpTransport 映射，仅作同值占位；流水线另有 watchdog 兜底。
        HttpTransportConfig transportConfig = HttpTransportConfig.builder()
                .connectTimeout(llmProperties.getConnectTimeout())
                .readTimeout(llmProperties.getReadTimeout())
                .responseTimeout(llmProperties.getReadTimeout())
                .build();
        // 单轮取全文与 ReAct 都走非流式：避免 SSE 增量帧 + usage 空末帧被消费方截断。
        // Formatter 只做 wire；调用方 GenerateOptions / LlmCallPolicy 由上层覆盖，工厂不因方言清空。
        return OpenAIChatModel.builder()
                .apiKey(snapshot.getApiKey())
                .baseUrl(endpoint.origin())
                .endpointPath(endpoint.path())
                .modelName(snapshot.getModel())
                .stream(false)
                .formatter(formatterFor(snapshot.getChatDialect()))
                .generateOptions(generateOptions(snapshot, maxTokens))
                .contextWindowSize(resolveContextWindowSize(snapshot))
                .httpTransport(new OkHttpTransport(transportConfig))
                .build();
    }

    /**
     * 显式元数据优先；否则按方言查 AgentScope 静态表，再回落 OPENAI 表；皆未命中为 0。
     */
    static int resolveContextWindowSize(ModelConfig snapshot) {
        if (snapshot == null) {
            return 0;
        }
        Integer configured = snapshot.getContextWindowTokens();
        if (configured != null && configured > 0) {
            return configured;
        }
        String modelName = snapshot.getModel();
        String dialect = ChatDialect.normalize(snapshot.getChatDialect());
        int fromDialect = ModelContextWindows.lookup(modelName, contextWindowTable(dialect));
        if (fromDialect > 0) {
            return fromDialect;
        }
        if (!ChatDialect.OPENAI.equals(dialect)) {
            return ModelContextWindows.lookup(modelName, ModelContextWindows.OPENAI);
        }
        return 0;
    }

    private static Map<String, Integer> contextWindowTable(String dialect) {
        return switch (dialect) {
            case ChatDialect.DEEPSEEK -> ModelContextWindows.DEEPSEEK;
            case ChatDialect.GLM -> ModelContextWindows.GLM;
            case ChatDialect.KIMI -> ModelContextWindows.KIMI;
            case ChatDialect.MINIMAX -> ModelContextWindows.MINIMAX;
            default -> ModelContextWindows.OPENAI;
        };
    }

    /** 模型级请求参数：目录 temperature + 可选输出预算 + 供应商静态头。 */
    static GenerateOptions generateOptions(ModelConfig snapshot, int maxTokens) {
        GenerateOptions.Builder options = GenerateOptions.builder();
        if (snapshot.getTemperature() != null) {
            options.temperature(snapshot.getTemperature());
        }
        if (maxTokens > 0) {
            options.maxTokens(maxTokens);
        }
        for (Map.Entry<String, String> entry :
                ProviderHeaders.sanitizeForOutbound(snapshot.getHeaders()).entrySet()) {
            options.additionalHeader(entry.getKey(), entry.getValue());
        }
        return options.build();
    }

    /**
     * 按有效方言选用 AgentScope 内置 Formatter；未知/空白回落 OpenAI 通用。
     * 本仓不平行实现 Formatter 逻辑。
     */
    @SuppressWarnings("rawtypes")
    static Formatter formatterFor(String chatDialect) {
        String dialect = ChatDialect.normalize(chatDialect);
        return switch (dialect) {
            case ChatDialect.DEEPSEEK -> new DeepSeekFormatter();
            case ChatDialect.GLM -> new GLMFormatter();
            case ChatDialect.KIMI -> new KimiFormatter();
            case ChatDialect.MINIMAX -> new MiniMaxFormatter();
            default -> new OpenAIChatFormatter();
        };
    }

    private static String cacheKey(ModelConfig snapshot, int maxTokens) {
        String id = snapshot.getId() == null ? "" : snapshot.getId();
        String baseUrl = snapshot.getBaseUrl() == null ? "" : snapshot.getBaseUrl();
        String apiKey = snapshot.getApiKey() == null ? "" : snapshot.getApiKey();
        String model = snapshot.getModel() == null ? "" : snapshot.getModel();
        String temperature = snapshot.getTemperature() == null ? "" : snapshot.getTemperature().toString();
        String pathStyle = snapshot.getPathStyle() == null ? "" : snapshot.getPathStyle().configValue();
        String endpointFingerprint = UpstreamEndpoint.forChat(snapshot).fullUrl();
        String chatDialect = ChatDialect.normalize(snapshot.getChatDialect());
        String contextWindow = snapshot.getContextWindowTokens() == null
                ? ""
                : snapshot.getContextWindowTokens().toString();
        String headersFp = ProviderHeaders.fingerprint(snapshot.getHeaders());
        return id + ":" + baseUrl + ":" + apiKey + ":" + model + ":" + temperature
                + ":" + maxTokens + ":" + pathStyle + ":" + endpointFingerprint + ":" + chatDialect
                + ":" + contextWindow + ":" + headersFp;
    }

    private record CachedModel(String key, Model model) {
    }
}
