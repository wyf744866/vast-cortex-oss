package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 目录模型门面：表行（{@code llm_model_config}）↔ 领域 {@link ModelConfig} 转换与读写
 * （config JSONB 序列化、api_key 加解密、probe 字段拷贝均内聚于此，设计 D4「领域/表行分离」）。
 */
public interface ModelConfigService {

    List<ModelConfig> findAll();

    List<ModelConfig> findByModelType(ModelType modelType);

    List<ModelConfig> findByProviderId(String providerId);

    Optional<ModelConfig> findById(String id);

    List<ModelConfig> findByIds(Collection<String> ids);

    boolean existsById(String id);

    void save(ModelConfig config);

    void deleteById(String id);

    /** 只更新探活列，不碰 updated_at，也不改 enabled。 */
    void updateProbe(String id, ProbeWriteDecision decision);
}
