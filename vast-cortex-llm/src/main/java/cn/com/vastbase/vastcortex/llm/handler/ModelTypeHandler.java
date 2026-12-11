package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 模型类型插件 SPI。类型差异（校验、构建、连通性探针）只留在 Handler。
 */
public interface ModelTypeHandler {

    ModelType type();

    void validate(ModelConfig cfg);

    ModelRuntime build(ModelConfig cfg);

    ModelRuntime verify(ModelRuntime runtime);

    /**
     * 按 {@link ModelType} 给 handler 建索引；输入为 null 时返回空表。
     */
    static Map<ModelType, ModelTypeHandler> indexByType(List<ModelTypeHandler> handlers) {
        Map<ModelType, ModelTypeHandler> map = new EnumMap<>(ModelType.class);
        if (handlers == null) {
            return map;
        }
        for (ModelTypeHandler handler : handlers) {
            map.put(handler.type(), handler);
        }
        return map;
    }
}
