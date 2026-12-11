package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.llm.entity.LlmProvider;

import java.util.List;
import java.util.Optional;

/**
 * 供应商登记。一个上游连接可挂多个目录模型。
 */
public interface LlmProviderService {

    List<LlmProvider> list();

    /** 出参 apiKey 为明文。 */
    Optional<LlmProvider> findById(String id);

    LlmProvider require(String id);

    LlmProvider create(LlmProvider provider);

    LlmProvider update(LlmProvider provider);

    void delete(String id);

    void checkConnectivity(String id);
}
