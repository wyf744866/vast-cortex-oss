package cn.com.vastbase.vastcortex.rag.vector.service;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.entity.RagIndexMeta;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.mapper.RagIndexMetaMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * {@link VectorIndexMetaService} 默认实现（原 VectorIndexMetaRepository 逻辑上移）。
 */
@Service
public class VectorIndexMetaServiceImpl implements VectorIndexMetaService {

    private static final Logger log = LoggerFactory.getLogger(VectorIndexMetaServiceImpl.class);

    private final RagIndexMetaMapper mapper;

    public VectorIndexMetaServiceImpl(RagIndexMetaMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public VectorIndexSnapshot load(CorpusKey corpusKey) {
        try {
            RagIndexMeta row = mapper.selectById(corpusKey.metaKey());
            if (row == null) {
                return null;
            }
            long updatedMs = row.getUpdatedAt() == null ? 0L : row.getUpdatedAt().toEpochMilli();
            return new VectorIndexSnapshot(
                    VectorIndexStatus.fromPersisted(row.getStatus()),
                    nullToEmpty(row.getCorpusHash()),
                    nullToEmpty(row.getEmbedModelId()),
                    row.getEmbedDimensions(),
                    nullToEmpty(row.getMessage()),
                    updatedMs);
        } catch (RuntimeException e) {
            log.warn("Failed to load rag_index_meta for {} (table may be missing): {}",
                    corpusKey, e.getMessage());
            return null;
        }
    }

    @Override
    public void persist(CorpusKey corpusKey, VectorIndexStatus status, String hash,
                        String modelId, Integer dim, String message) {
        try {
            // UPDATE-then-INSERT（设计 D3）
            int updated = mapper.update(null, Wrappers.<RagIndexMeta>lambdaUpdate()
                    .set(RagIndexMeta::getStatus, status.name())
                    .set(RagIndexMeta::getCorpusHash, hash)
                    .set(RagIndexMeta::getEmbedModelId, modelId)
                    .set(RagIndexMeta::getEmbedDimensions, dim)
                    .set(RagIndexMeta::getMessage, message == null ? "" : message)
                    .set(RagIndexMeta::getUpdatedAt, Instant.now())
                    .eq(RagIndexMeta::getId, corpusKey.metaKey()));
            if (updated == 0) {
                RagIndexMeta row = new RagIndexMeta();
                row.setId(corpusKey.metaKey());
                row.setStatus(status.name());
                row.setCorpusHash(hash);
                row.setEmbedModelId(modelId);
                row.setEmbedDimensions(dim);
                row.setMessage(message == null ? "" : message);
                mapper.insert(row);
            }
        } catch (RuntimeException e) {
            log.warn("Failed to persist rag_index_meta for {} (table may be missing): {}",
                    corpusKey, e.getMessage());
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
