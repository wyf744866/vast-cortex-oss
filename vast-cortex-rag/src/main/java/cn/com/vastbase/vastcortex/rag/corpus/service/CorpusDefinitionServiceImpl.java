package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.common.auth.ShareConfigDefaults;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDefinitionRecord;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDefinitionMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@link CorpusDefinitionService} 默认实现（原 CorpusDefinitionRepository 逻辑上移，
 * 含表缺失容错与坏行跳过语义）。
 */
@Service
public class CorpusDefinitionServiceImpl implements CorpusDefinitionService {

    private static final Logger log = LoggerFactory.getLogger(CorpusDefinitionServiceImpl.class);
    private static final TypeReference<List<String>> FILTER_KEYS_TYPE = new TypeReference<>() {
    };
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    /** 无显式创建者时（BUNDLED 启动注入、历史路径）回落种子 superadmin id，与 V8 回填一致。 */
    private static final String SEEDED_CREATED_BY = "admin";

    private final CorpusDefinitionMapper mapper;

    public CorpusDefinitionServiceImpl(CorpusDefinitionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<CorpusDefinition> findAll() {
        try {
            List<CorpusDefinitionRecord> rows = mapper.selectList(Wrappers.<CorpusDefinitionRecord>lambdaQuery()
                    .orderByAsc(CorpusDefinitionRecord::getCorpusKey));
            List<CorpusDefinition> out = new ArrayList<>();
            for (CorpusDefinitionRecord row : rows) {
                CorpusDefinition domain = toDomainChecked(row);
                if (domain != null) {
                    out.add(domain);
                }
            }
            return List.copyOf(out);
        } catch (IllegalStateException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Failed to load rag_corpus_definition (table may be missing): {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public boolean insertIfAbsent(CorpusDefinition definition) {
        if (findByKey(definition.key()).isPresent()) {
            return false;
        }
        CorpusDefinitionRecord row = toRecord(definition);
        applyOwnershipDefaults(row);
        mapper.insert(row);
        return true;
    }

    @Override
    public Optional<CorpusDefinition> findByKey(CorpusKey key) {
        try {
            return Optional.ofNullable(toDomainChecked(mapper.selectById(key.value())));
        } catch (RuntimeException e) {
            log.warn("Failed to load rag_corpus_definition for {}: {}", key, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void upsert(CorpusDefinition definition) {
        CorpusDefinitionRecord row = toRecord(definition);
        row.setUpdatedAt(Instant.now());
        // UPDATE-then-INSERT（设计 D3）
        int updated = mapper.updateById(row);
        if (updated == 0) {
            row.setUpdatedAt(null);
            applyOwnershipDefaults(row);
            mapper.insert(row);
        }
    }

    @Override
    public void assignCreator(CorpusKey key, String createdBy) {
        if (createdBy == null || createdBy.isBlank()) {
            return;
        }
        mapper.update(null, Wrappers.<CorpusDefinitionRecord>lambdaUpdate()
                .eq(CorpusDefinitionRecord::getCorpusKey, key.value())
                .set(CorpusDefinitionRecord::getCreatedBy, createdBy.trim()));
    }

    @Override
    public int countManaged() {
        Long count = mapper.selectCount(Wrappers.<CorpusDefinitionRecord>lambdaQuery()
                .eq(CorpusDefinitionRecord::getOrigin, CorpusOrigin.MANAGED.name()));
        return count == null ? 0 : count.intValue();
    }

    @Override
    public void delete(CorpusKey key) {
        mapper.deleteById(key.value());
    }

    /** BUNDLED 行损坏直接抛；MANAGED 行跳过（原 Repository 语义）。 */
    private CorpusDefinition toDomainChecked(CorpusDefinitionRecord row) {
        if (row == null) {
            return null;
        }
        try {
            return toDomain(row);
        } catch (RuntimeException e) {
            if (CorpusOrigin.BUNDLED.name().equals(row.getOrigin())) {
                throw new IllegalStateException(
                        "Invalid BUNDLED rag_corpus_definition row: " + row.getCorpusKey(), e);
            }
            log.error("Skip invalid rag_corpus_definition row corpus_key={}: {}",
                    row.getCorpusKey(), e.getMessage());
            return null;
        }
    }

    private static CorpusDefinition toDomain(CorpusDefinitionRecord row) {
        CorpusKey key = CorpusKey.of(row.getCorpusKey());
        ChunkPolicyType policyType = ChunkPolicyType.fromPersisted(row.getChunkPolicyType());
        return new CorpusDefinition(
                key,
                row.getDisplayName(),
                row.getDescription(),
                CorpusOrigin.fromPersisted(row.getOrigin()),
                row.getDirectoryName(),
                parseFilterKeys(row.getFilterKeysJson()),
                new ChunkPolicy(policyType, row.getChunkPolicyParams()),
                row.getTopK() == null ? 0 : row.getTopK(),
                row.getDocumentCount() == null ? 0 : row.getDocumentCount(),
                row.isEnabled(),
                row.isIndexStale());
    }

    /** 仅新插入行补 NOT NULL 列；更新路径保持 null 以免覆盖库内值。 */
    private static void applyOwnershipDefaults(CorpusDefinitionRecord row) {
        if (row.getCreatedBy() == null || row.getCreatedBy().isBlank()) {
            row.setCreatedBy(SEEDED_CREATED_BY);
        }
        if (row.getShareConfig() == null || row.getShareConfig().isBlank()) {
            row.setShareConfig(ShareConfigDefaults.GLOBAL_JSON);
        }
    }

    private static CorpusDefinitionRecord toRecord(CorpusDefinition definition) {
        CorpusDefinitionRecord row = new CorpusDefinitionRecord();
        row.setCorpusKey(definition.key().value());
        row.setDisplayName(definition.displayName());
        row.setDescription(definition.description());
        row.setOrigin(definition.origin().name());
        row.setDirectoryName(definition.directoryName());
        row.setFilterKeysJson(toFilterKeysJson(definition.filterKeys()));
        row.setChunkPolicyType(definition.chunkPolicy().type().name());
        row.setChunkPolicyParams(definition.chunkPolicy().paramsJson());
        row.setTopK(definition.topK());
        row.setDocumentCount(definition.documentCount());
        row.setEnabled(definition.enabled());
        row.setIndexStale(definition.indexStale());
        return row;
    }

    private static List<String> parseFilterKeys(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> keys = OBJECT_MAPPER.readValue(json, FILTER_KEYS_TYPE);
            if (keys == null) {
                return List.of();
            }
            return List.copyOf(keys);
        } catch (Exception e) {
            log.warn("Invalid filter_keys_json, using empty list: {}", e.getMessage());
            return List.of();
        }
    }

    private static String toFilterKeysJson(List<String> filterKeys) {
        try {
            return OBJECT_MAPPER.writeValueAsString(filterKeys == null ? List.of() : filterKeys);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize filter keys", e);
        }
    }
}
