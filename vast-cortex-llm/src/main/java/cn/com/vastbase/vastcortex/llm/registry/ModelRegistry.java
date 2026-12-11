package cn.com.vastbase.vastcortex.llm.registry;

import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按模型 id 缓存进程内运行时。选用哪一条由系统模型别名决定，本表不做单活槽。
 */
@Component
public class ModelRegistry {

    private final Map<String, ModelRuntime> byId = new ConcurrentHashMap<>();

    public void register(ModelRuntime runtime) {
        if (runtime != null && runtime.modelId() != null) {
            byId.put(runtime.modelId(), runtime);
        }
    }

    public void unregister(String modelId) {
        if (modelId != null) {
            byId.remove(modelId);
        }
    }

    public ModelRuntime findById(String modelId) {
        return modelId == null ? null : byId.get(modelId);
    }
}
