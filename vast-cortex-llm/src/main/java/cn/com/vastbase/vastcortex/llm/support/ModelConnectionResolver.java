package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;
import cn.com.vastbase.vastcortex.llm.mapper.LlmProviderMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 目录挂供应商。网关、拉取和进程内对话用到连接时：
 * {@code baseUrl} 始终取供应商；{@code apiKey} 模型非空则覆盖，否则用供应商；
 * 有效 chat 方言由供应商 {@code templateId} 经模板清单派生写入运行时副本；
 * 静态出站 {@code headers} 取自供应商。不回写目录行。
 * <p>
 * 只读 Mapper + 解密，不依赖 {@code LlmProviderService}：后者写路径要刷新运行时，
 * 会再经过本 Resolver，构造期注入会成环（迁移前同为依赖 Repository 只读面）。
 */
@Component
public class ModelConnectionResolver {

    private final LlmProviderMapper providerMapper;
    private final LlmCryptoService crypto;

    public ModelConnectionResolver(LlmProviderMapper providerMapper, LlmCryptoService crypto) {
        this.providerMapper = providerMapper;
        this.crypto = crypto;
    }

    public ModelConfig attach(ModelConfig source) {
        if (source == null) {
            return null;
        }
        ModelConfig copy = source.copy();
        String templateId = null;
        String providerId = copy.getProviderId();
        if (providerId != null && !providerId.isBlank()) {
            LlmProvider row = providerMapper.selectById(providerId);
            if (row == null) {
                throw new VastCortexNotFoundException("provider not found: " + providerId);
            }
            copy.setBaseUrl(row.getBaseUrl());
            String modelKey = copy.getApiKey();
            if (modelKey == null || modelKey.isBlank()) {
                copy.setApiKey(decrypt(row.getApiKey()));
            }
            copy.setHeaders(ProviderHeaders.copyOrEmpty(row.getHeaders()));
            templateId = row.getTemplateId();
        } else {
            copy.setHeaders(Map.of());
        }
        // 无供应商或自定义（templateId 空）→ OPENAI
        copy.setChatDialect(BuiltinProviderTemplates.resolveDialect(templateId));
        return copy;
    }

    private String decrypt(String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return null;
        }
        return crypto.decrypt(cipher);
    }
}
