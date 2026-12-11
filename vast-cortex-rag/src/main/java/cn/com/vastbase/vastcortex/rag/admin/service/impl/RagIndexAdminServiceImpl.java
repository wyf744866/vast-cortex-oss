package cn.com.vastbase.vastcortex.rag.admin.service.impl;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.admin.model.RagIndexStatusView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagIndexAdminService;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class RagIndexAdminServiceImpl implements RagIndexAdminService {

    private final CorpusRegistry corpusRegistry;
    private final VectorIndexStateHolder stateHolder;

    public RagIndexAdminServiceImpl(
            CorpusRegistry corpusRegistry,
            VectorIndexStateHolder stateHolder) {
        this.corpusRegistry = corpusRegistry;
        this.stateHolder = stateHolder;
    }

    @Override
    public RagIndexStatusView status() {
        return new RagIndexStatusView(aggregateStatus(collectContributingSnapshots()));
    }

    List<VectorIndexSnapshot> collectContributingSnapshots() {
        List<VectorIndexSnapshot> contributing = new ArrayList<>();
        for (CorpusDefinition definition : corpusRegistry.listEnabled()) {
            if (definition.documentCount() <= 0) {
                continue;
            }
            VectorIndexSnapshot snap = stateHolder.snapshot(definition.key());
            if (snap.status() != VectorIndexStatus.EMPTY) {
                contributing.add(snap);
            }
        }
        return contributing;
    }

    /**
     * D10：仅统计有向量索引活动的语料（非 {@code EMPTY}）；无贡献库 → {@code READY}；
     * {@code exactIndexError} 不拉低全局。
     */
    static VectorIndexStatus aggregateStatus(List<VectorIndexSnapshot> contributing) {
        if (contributing.isEmpty()) {
            return VectorIndexStatus.READY;
        }
        for (VectorIndexSnapshot snap : contributing) {
            if (snap.status() == VectorIndexStatus.FAILED) {
                return VectorIndexStatus.FAILED;
            }
        }
        for (VectorIndexSnapshot snap : contributing) {
            if (snap.status() == VectorIndexStatus.BUILDING) {
                return VectorIndexStatus.BUILDING;
            }
        }
        for (VectorIndexSnapshot snap : contributing) {
            if (snap.status() == VectorIndexStatus.DEGRADED) {
                return VectorIndexStatus.DEGRADED;
            }
        }
        return VectorIndexStatus.READY;
    }
}
