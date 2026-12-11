package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.entity.RemoteKnowledgeConnectionRecord;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnsupportedTypeException;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import org.springframework.stereotype.Component;

/**
 * 列数据集 / 进程内检索共用：加载已启用连接并解析适配器。
 * 失败统一为 {@link RemoteKnowledgeUnavailableException}，避免两处翻译漂移。
 */
@Component
public class RemoteKnowledgeConnectionAccess {

    private final RemoteKnowledgeConnectionMapper mapper;
    private final LlmCryptoService crypto;
    private final RemoteKnowledgeAdapterRegistry registry;

    public RemoteKnowledgeConnectionAccess(RemoteKnowledgeConnectionMapper mapper,
                                           LlmCryptoService crypto,
                                           RemoteKnowledgeAdapterRegistry registry) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.registry = registry;
    }

    public RemoteKnowledgeConnection requireEnabled(String connectionId) {
        RemoteKnowledgeConnectionRecord row = mapper.selectById(connectionId);
        if (row == null) {
            throw RemoteKnowledgeUnavailableException.notFound();
        }
        RemoteKnowledgeConnection connection = row.toDomain(crypto);
        if (!connection.isEnabled()) {
            throw RemoteKnowledgeUnavailableException.disabled();
        }
        return connection;
    }

    public RemoteKnowledgeAdapter requireAdapter(RemoteKnowledgeConnection connection) {
        try {
            return registry.get(connection.getType());
        } catch (RemoteKnowledgeUnsupportedTypeException e) {
            throw RemoteKnowledgeUnavailableException.unsupportedType(connection.getType());
        }
    }
}
