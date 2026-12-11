package cn.com.vastbase.vastcortex.rag.remote.adapter;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.rag.remote.model.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按 {@code connection.type} 分发的远程知识适配器。
 */
public interface RemoteKnowledgeAdapter {

    String type();

    ProbeAttempt probe(RemoteKnowledgeConnection connection);

    RemoteDatasetPage listDatasets(RemoteKnowledgeConnection connection, RemoteDatasetQuery query);

    List<RemoteHit> retrieve(RemoteKnowledgeConnection connection, RemoteRetrievalRequest request);

    /**
     * 校验并归一化类型专属 {@code extra}；未知键或越界值抛出业务异常。
     * 只返回用户显式给出的键，便于以后调整缺省值。
     */
    Map<String, Object> normalizeExtra(Map<String, Object> rawExtra);

    /**
     * 合并类型专属缺省后的 {@code extra}（管理面生效值 / 检索入参共用）。
     * 默认原样拷贝；有专属缺省的类型覆盖本方法。
     */
    default Map<String, Object> effectiveExtra(Map<String, Object> rawExtra) {
        if (rawExtra == null || rawExtra.isEmpty()) {
            return new LinkedHashMap<>();
        }
        return new LinkedHashMap<>(rawExtra);
    }

    /**
     * 通用缺省（{@link RemoteRetrievalConfig#effective()}）+ 类型专属 {@link #effectiveExtra}。
     */
    default RemoteRetrievalConfig effectiveConfig(RemoteRetrievalConfig stored) {
        RemoteRetrievalConfig base = stored == null
                ? RemoteRetrievalConfig.empty().effective()
                : stored.effective();
        base.setExtra(effectiveExtra(base.getExtra()));
        return base;
    }
}
