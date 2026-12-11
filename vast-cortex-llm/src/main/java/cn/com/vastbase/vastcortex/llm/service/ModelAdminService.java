package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelProbeResult;
import cn.com.vastbase.vastcortex.llm.model.ModelType;

import java.util.List;

/**
 * 统一模型管理面。按 {@link ModelType} 查 Handler；类型差异只留在 Handler。
 * 选用哪一条模型由系统模型别名决定，本接口不做行级激活。
 */
public interface ModelAdminService {

    List<ModelConfig> list(ModelType type);

    /**
     * 按 id 获取，不校验 {@link ModelType}。
     */
    ModelConfig get(String id);

    ModelConfig get(String id, ModelType type);

    ModelConfig create(ModelConfig cfg);

    ModelConfig update(ModelConfig cfg);

    void delete(String id, ModelType type);

    /**
     * 删除目录模型并 unregister，不 bump 配置版本。
     * 供批量清理在批末统一 {@code ConfigRevisionService#increment}。
     */
    void purge(String id, ModelType type);

    ModelProbeResult test(String id, ModelType type);
}
