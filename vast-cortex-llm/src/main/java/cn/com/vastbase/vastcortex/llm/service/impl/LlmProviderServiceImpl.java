package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.registry.CatalogRuntimeRefresher;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.llm.service.LlmProviderService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class LlmProviderServiceImpl implements LlmProviderService {

    private static final String MODELS_PATH = "/models";
    private static final String AUTH_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final int CONNECTIVITY_OK_MAX = 499;
    private static final String PROVIDER_IN_USE = "该提供商下仍有目录模型";
    private static final String BUILTIN_NOT_DELETABLE = "内置供应商不可删除";

    private final LlmProviderMapper mapper;
    private final LlmCryptoService crypto;
    private final ModelConfigService modelConfigService;
    private final ConfigRevisionService configRevisionService;
    private final CatalogRuntimeRefresher runtimeRefresher;
    private final HttpClient httpClient;
    private final Duration readTimeout;

    public LlmProviderServiceImpl(LlmProviderMapper mapper,
                                  LlmCryptoService crypto,
                                  ModelConfigService modelConfigService,
                                  ConfigRevisionService configRevisionService,
                                  CatalogRuntimeRefresher runtimeRefresher,
                                  LlmProperties llmProperties) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.modelConfigService = modelConfigService;
        this.configRevisionService = configRevisionService;
        this.runtimeRefresher = runtimeRefresher;
        this.readTimeout = llmProperties.getReadTimeout();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(llmProperties.getConnectTimeout())
                .build();
    }

    /** 出参 apiKey 为明文（复制后再解密，不改 Mapper 缓存里的密文）。 */
    @Override
    public List<LlmProvider> list() {
        List<LlmProvider> rows = mapper.selectList(Wrappers.<LlmProvider>lambdaQuery()
                .orderByAsc(LlmProvider::getName));
        List<LlmProvider> decrypted = new ArrayList<>();
        for (LlmProvider row : rows) {
            decrypted.add(decryptCopy(row));
        }
        return decrypted;
    }

    /** 出参 apiKey 为明文。 */
    @Override
    public Optional<LlmProvider> findById(String id) {
        LlmProvider row = mapper.selectById(id);
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(decryptCopy(row));
    }

    @Override
    public LlmProvider require(String id) {
        return findById(id)
                .orElseThrow(() -> new VastCortexNotFoundException("provider not found: " + id));
    }

    @Override
    public LlmProvider create(LlmProvider provider) {
        requireNameAndUrl(provider);
        LlmProvider saved = insert(provider);
        configRevisionService.increment();
        return saved;
    }

    /**
     * 先预检挂载的 absolute 模型端点，再落库并 refresh；同一事务内失败则回滚，
     * 避免「接口 400、库里已是坏 baseUrl」的半提交。
     */
    @Override
    @Transactional
    public LlmProvider update(LlmProvider provider) {
        requireNameAndUrl(provider);
        validateLinkedAbsoluteEndpoints(provider);
        LlmProvider saved = doUpdate(provider);
        runtimeRefresher.refreshProvider(saved.getId());
        configRevisionService.increment();
        return saved;
    }

    /**
     * 供应商 baseUrl 变更时，对 pathStyle=absolute 的挂载模型用新地址试解析；
     * connectionOnly（rerank）不会走 refresh 构建，必须在此挡住。
     */
    private void validateLinkedAbsoluteEndpoints(LlmProvider provider) {
        if (provider.getId() == null || provider.getId().isBlank()) {
            return;
        }
        List<ModelConfig> linked = modelConfigService.findByProviderId(provider.getId());
        for (ModelConfig row : linked) {
            if (row.getPathStyle() == null || !row.getPathStyle().isAbsolute()) {
                continue;
            }
            ModelConfig probe = row.copy();
            probe.setBaseUrl(provider.getBaseUrl());
            UpstreamEndpoint.validateResolvable(probe);
        }
    }

    @Override
    public void delete(String id) {
        LlmProvider existing = mapper.selectById(id);
        if (existing == null) {
            throw new VastCortexNotFoundException("provider not found: " + id);
        }
        if (existing.isBuiltin()) {
            throw new VastCortexBadRequestException(BUILTIN_NOT_DELETABLE);
        }
        List<ModelConfig> linked = modelConfigService.findByProviderId(id);
        if (!linked.isEmpty()) {
            throw new VastCortexBadRequestException(PROVIDER_IN_USE);
        }
        int deleted = mapper.deleteById(id);
        if (deleted == 0) {
            throw new VastCortexNotFoundException("provider not found: " + id);
        }
        configRevisionService.increment();
    }

    @Override
    public void checkConnectivity(String id) {
        LlmProvider provider = require(id);
        String url = modelsUrl(provider.getBaseUrl());
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(readTimeout)
                .GET();
        String apiKey = provider.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            request.header(AUTH_HEADER, BEARER_PREFIX + apiKey);
        }
        for (Map.Entry<String, String> entry :
                ProviderHeaders.sanitizeForOutbound(provider.getHeaders()).entrySet()) {
            request.header(entry.getKey(), entry.getValue());
        }
        try {
            HttpResponse<Void> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() > CONNECTIVITY_OK_MAX) {
                throw new VastCortexLLMUnavailableException("provider connectivity failed");
            }
        } catch (VastCortexLLMUnavailableException e) {
            throw e;
        } catch (Exception e) {
            throw new VastCortexLLMUnavailableException("provider connectivity failed");
        }
    }

    private LlmProvider insert(LlmProvider provider) {
        String id = provider.getId();
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        String plainKey = SecretWriteGuard.normalizeIncoming(provider.getApiKey());
        Instant now = Instant.now();
        provider.setId(id);
        provider.setApiKey(encryptOptional(plainKey));
        provider.setHeaders(ProviderHeaders.normalizeForWrite(provider.getHeaders()));
        provider.setCreatedAt(now);
        provider.setUpdatedAt(now);
        mapper.insert(provider);
        provider.setApiKey(plainKey);
        return provider;
    }

    /** 出参 apiKey 为按入参语义回填的明文/保留值（原 Repository.update 行为）。 */
    private LlmProvider doUpdate(LlmProvider provider) {
        LlmProvider existing = mapper.selectById(provider.getId());
        if (existing == null) {
            throw new VastCortexNotFoundException("provider not found: " + provider.getId());
        }
        String apiKey = provider.getApiKey();
        String cipher;
        if (SecretWriteGuard.shouldKeepExisting(apiKey)) {
            // 保留分支：入参哨兵换回库内值；出参以明文呈现（与旧 Repository 行为一致）
            cipher = existing.getApiKey();
            apiKey = decrypt(existing.getApiKey());
        } else {
            apiKey = apiKey.trim();
            cipher = encryptOptional(apiKey);
        }
        // null = 请求未带 headers 字段，保留库内；空对象 = 清空；有键则合并（掩码保留）
        Map<String, String> incomingHeaders = provider.getHeaders();
        Map<String, String> mergedHeaders = incomingHeaders == null
                ? ProviderHeaders.copyOrEmpty(existing.getHeaders())
                : ProviderHeaders.mergeForUpdate(incomingHeaders, existing.getHeaders());
        provider.setApiKey(apiKey);
        provider.setHeaders(mergedHeaders);
        provider.setTemplateId(existing.getTemplateId());
        provider.setUpdatedAt(Instant.now());
        // 两参 set 不带实体 @TableField typeHandler，Map 会按 hstore 绑 jsonb → 500；须显式 mapping
        mapper.update(null, Wrappers.<LlmProvider>lambdaUpdate()
                .set(LlmProvider::getName, provider.getName())
                .set(LlmProvider::getBaseUrl, provider.getBaseUrl())
                .set(LlmProvider::getApiKey, cipher)
                .set(LlmProvider::getHeaders, mergedHeaders,
                        "typeHandler=cn.com.vastbase.vastcortex.common.typehandler.JsonbStringMapTypeHandler")
                .set(LlmProvider::getUpdatedAt, provider.getUpdatedAt())
                .eq(LlmProvider::getId, provider.getId()));
        return provider;
    }

    private String decrypt(String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return null;
        }
        return crypto.decrypt(cipher);
    }

    /**
     * 复制后再解密。MyBatis 一级缓存按会话复用同一实体；原位改 apiKey 会把明文留在缓存里，
     * 同一次创建模型会先 {@code require} 再 {@code selectById}，第二次拿到明文再当密文解，Base64 直接失败。
     */
    private LlmProvider decryptCopy(LlmProvider row) {
        LlmProvider copy = copyRow(row);
        String cipher = row.getApiKey();
        if (cipher == null || cipher.isBlank()) {
            copy.setApiKey(null);
            return copy;
        }
        copy.setApiKey(crypto.decrypt(cipher));
        return copy;
    }

    private static LlmProvider copyRow(LlmProvider row) {
        LlmProvider copy = new LlmProvider();
        copy.setId(row.getId());
        copy.setName(row.getName());
        copy.setBaseUrl(row.getBaseUrl());
        copy.setApiKey(row.getApiKey());
        copy.setTemplateId(row.getTemplateId());
        copy.setHeaders(ProviderHeaders.copyOrEmpty(row.getHeaders()));
        copy.setCreatedAt(row.getCreatedAt());
        copy.setUpdatedAt(row.getUpdatedAt());
        return copy;
    }

    private String encryptOptional(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return null;
        }
        return crypto.encrypt(apiKey);
    }

    private static void requireNameAndUrl(LlmProvider provider) {
        if (provider.getName() == null || provider.getName().isBlank()) {
            throw new VastCortexBadRequestException("provider name is required");
        }
        if (provider.getBaseUrl() == null || provider.getBaseUrl().isBlank()) {
            throw new VastCortexBadRequestException("provider baseUrl is required");
        }
    }

    private static String modelsUrl(String baseUrl) {
        String trimmed = baseUrl.trim();
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + MODELS_PATH;
    }
}
