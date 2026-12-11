package cn.com.vastbase.vastcortex.rag.remote.adapter;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnsupportedTypeException;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 收集 Spring 容器内全部 {@link RemoteKnowledgeAdapter}，按 {@link RemoteKnowledgeAdapter#type()} 索引。
 */
@Component
public class RemoteKnowledgeAdapterRegistry {

    private static final String TYPE_UNSUPPORTED = "unsupported remote knowledge type: ";

    private final Map<String, RemoteKnowledgeAdapter> byType = new HashMap<>();

    public RemoteKnowledgeAdapterRegistry(List<RemoteKnowledgeAdapter> adapters) {
        if (adapters == null) {
            return;
        }
        for (RemoteKnowledgeAdapter adapter : adapters) {
            if (adapter == null || adapter.type() == null || adapter.type().isBlank()) {
                continue;
            }
            String type = adapter.type().trim();
            RemoteKnowledgeAdapter previous = byType.put(type, adapter);
            if (previous != null) {
                throw new IllegalStateException("duplicate remote knowledge adapter for type: " + type);
            }
        }
    }

    /** 写入校验：未知类型 → 400。 */
    public RemoteKnowledgeAdapter requireSupported(String type) {
        String normalized = normalizeType(type);
        RemoteKnowledgeAdapter adapter = byType.get(normalized);
        if (adapter == null) {
            throw new VastCortexBadRequestException(TYPE_UNSUPPORTED + normalized);
        }
        return adapter;
    }

    /** 运行期取适配器：未知类型 → 专用异常。 */
    public RemoteKnowledgeAdapter get(String type) {
        String normalized = normalizeType(type);
        RemoteKnowledgeAdapter adapter = byType.get(normalized);
        if (adapter == null) {
            throw new RemoteKnowledgeUnsupportedTypeException(normalized);
        }
        return adapter;
    }

    public boolean isSupported(String type) {
        return byType.containsKey(normalizeType(type));
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return "";
        }
        return type.trim();
    }
}
