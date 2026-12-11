package cn.com.vastbase.vastcortex.rag.remote.service.impl;

import cn.com.vastbase.vastcortex.common.auth.ShareConfigDefaults;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexCryptoException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.entity.KnowledgeProject;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.entity.RemoteKnowledgeConnectionRecord;
import cn.com.vastbase.vastcortex.rag.remote.mapper.KnowledgeProjectMapper;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import cn.com.vastbase.vastcortex.rag.remote.probe.RemoteKnowledgeProbeService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeConnectionAccess;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 远程知识连接 CRUD：类型经适配器注册表校验。检索参数不落连接，见 RetrieveService / Agent 绑定。
 */
@Service
public class RemoteKnowledgeServiceImpl implements RemoteKnowledgeService {

    private static final String API_KEY_REQUIRED = "apiKey is required";
    private static final String UNKNOWN_PROJECT = "unknown project: ";

    private final RemoteKnowledgeConnectionMapper mapper;
    private final KnowledgeProjectMapper projectMapper;
    private final LlmCryptoService crypto;
    private final ConfigRevisionService configRevisionService;
    private final RemoteKnowledgeProbeService probeService;
    private final RemoteKnowledgeAdapterRegistry adapterRegistry;
    private final RemoteKnowledgeConnectionAccess connectionAccess;

    public RemoteKnowledgeServiceImpl(RemoteKnowledgeConnectionMapper mapper,
                                      KnowledgeProjectMapper projectMapper,
                                      LlmCryptoService crypto,
                                      ConfigRevisionService configRevisionService,
                                      RemoteKnowledgeProbeService probeService,
                                      RemoteKnowledgeAdapterRegistry adapterRegistry,
                                      RemoteKnowledgeConnectionAccess connectionAccess) {
        this.mapper = mapper;
        this.projectMapper = projectMapper;
        this.crypto = crypto;
        this.configRevisionService = configRevisionService;
        this.probeService = probeService;
        this.adapterRegistry = adapterRegistry;
        this.connectionAccess = connectionAccess;
    }

    @Override
    public List<RemoteKnowledgeConnection> list() {
        List<RemoteKnowledgeConnection> rows = listQuiet();
        probeService.probeEnabledAllAsync();
        return rows;
    }

    @Override
    public List<RemoteKnowledgeConnection> listEnabled() {
        return toDomain(mapper.selectList(Wrappers.<RemoteKnowledgeConnectionRecord>lambdaQuery()
                .eq(RemoteKnowledgeConnectionRecord::isEnabled, true)
                .orderByAsc(RemoteKnowledgeConnectionRecord::getName)));
    }

    @Override
    public List<RemoteKnowledgeConnection> listQuiet() {
        return toDomain(mapper.selectList(Wrappers.<RemoteKnowledgeConnectionRecord>lambdaQuery()
                .orderByAsc(RemoteKnowledgeConnectionRecord::getName)));
    }

    @Override
    public RemoteKnowledgeConnection get(String id) {
        RemoteKnowledgeConnectionRecord row = mapper.selectById(id);
        if (row == null) {
            throw new VastCortexNotFoundException("remote knowledge connection not found");
        }
        return row.toDomain(crypto);
    }

    @Override
    public RemoteKnowledgeConnection create(RemoteKnowledgeConnection connection) {
        return create(connection, null);
    }

    @Override
    public RemoteKnowledgeConnection create(RemoteKnowledgeConnection connection, String createdBy) {
        if (connection.getApiKey() == null || connection.getApiKey().isBlank()) {
            throw new VastCortexBadRequestException(API_KEY_REQUIRED);
        }
        RemoteKnowledgeConnection saved = insert(connection, createdBy);
        configRevisionService.increment();
        probeService.probeOneAsync(saved.getId());
        return saved;
    }

    @Override
    public RemoteKnowledgeConnection update(RemoteKnowledgeConnection connection) {
        UpdateOutcome outcome = doUpdate(connection);
        if (outcome.connectivityChanged) {
            configRevisionService.increment();
            probeService.probeOneAsync(outcome.connection.getId());
        }
        return outcome.connection;
    }

    @Override
    @Transactional
    public void delete(String id) {
        projectMapper.delete(Wrappers.<KnowledgeProject>lambdaQuery()
                .eq(KnowledgeProject::getKnowledgeId, id));
        int deleted = mapper.deleteById(id);
        if (deleted == 0) {
            throw new VastCortexNotFoundException("remote knowledge connection not found");
        }
        configRevisionService.increment();
    }

    @Override
    public void refreshProbe(String id) {
        get(id);
        probeService.probeOneAsync(id);
    }

    @Override
    public RemoteDatasetPage listDatasets(String id, RemoteDatasetQuery query) {
        RemoteKnowledgeConnection connection = connectionAccess.requireEnabled(id);
        RemoteKnowledgeAdapter adapter = connectionAccess.requireAdapter(connection);
        return adapter.listDatasets(connection, query);
    }

    @Override
    public List<String> listProjects(String id) {
        get(id);
        List<String> projects = new ArrayList<>();
        for (KnowledgeProject row : projectMapper.selectList(Wrappers.<KnowledgeProject>lambdaQuery()
                .eq(KnowledgeProject::getKnowledgeId, id)
                .orderByAsc(KnowledgeProject::getProjectName))) {
            projects.add(row.getProjectName());
        }
        return projects;
    }

    @Override
    public Map<String, List<String>> listProjectAnnotations() {
        Map<String, List<String>> byKnowledge = new LinkedHashMap<>();
        for (KnowledgeProject row : projectMapper.selectList(Wrappers.<KnowledgeProject>lambdaQuery()
                .orderByAsc(KnowledgeProject::getKnowledgeId)
                .orderByAsc(KnowledgeProject::getProjectName))) {
            byKnowledge.computeIfAbsent(row.getKnowledgeId(), k -> new ArrayList<>()).add(row.getProjectName());
        }
        return byKnowledge;
    }

    @Override
    @Transactional
    public void saveProjects(String id, List<String> projects) {
        get(id);
        requireKnownProjects(projects);
        replaceProjects(id, projects);
        configRevisionService.increment();
    }

    private List<RemoteKnowledgeConnection> toDomain(List<RemoteKnowledgeConnectionRecord> rows) {
        List<RemoteKnowledgeConnection> out = new ArrayList<>(rows.size());
        for (RemoteKnowledgeConnectionRecord row : rows) {
            out.add(row.toDomain(crypto));
        }
        return out;
    }

    private RemoteKnowledgeConnection insert(RemoteKnowledgeConnection connection, String createdBy) {
        String type = requireSupportedType(connection.getType());
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        RemoteKnowledgeConnectionRecord row = RemoteKnowledgeConnectionRecord.of(connection, crypto);
        row.setId(id);
        row.setType(type);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        String owner = createdBy;
        if (owner == null || owner.isBlank()) {
            owner = "admin";
        }
        row.setCreatedBy(owner.trim());
        row.setShareConfig(ShareConfigDefaults.GLOBAL_JSON);
        mapper.insert(row);
        connection.setId(id);
        connection.setType(type);
        return connection;
    }

    /**
     * @return 变更结果；连通性未变时不 bump revision、不探活，且保留原 {@code updated_at}
     *         （探活 CAS / 去抖仍以该时间戳为依据）。
     */
    UpdateOutcome doUpdate(RemoteKnowledgeConnection connection) {
        RemoteKnowledgeConnectionRecord existing = mapper.selectById(connection.getId());
        if (existing == null) {
            throw new VastCortexNotFoundException("remote knowledge connection not found");
        }
        String type = requireSupportedType(connection.getType());

        boolean apiKeyProvided = connection.getApiKey() != null && !connection.getApiKey().isBlank();
        boolean connectivityChanged = connectivityChanged(existing, connection, type, apiKeyProvided);

        RemoteKnowledgeConnectionRecord row = RemoteKnowledgeConnectionRecord.of(connection, crypto);
        if (row.getApiKey() == null) {
            row.setApiKey(existing.getApiKey());
            connection.setApiKey(decryptApiKeyOrNull(existing.getApiKey()));
        }
        row.setType(type);
        row.setCreatedBy(existing.getCreatedBy());
        row.setShareConfig(existing.getShareConfig());
        if (connectivityChanged) {
            row.setUpdatedAt(Instant.now());
        } else {
            row.setUpdatedAt(existing.getUpdatedAt());
        }
        mapper.updateById(row);
        connection.setType(type);
        connection.setUpdatedAt(row.getUpdatedAt());
        return new UpdateOutcome(connection, connectivityChanged);
    }

    private String requireSupportedType(String type) {
        if (type == null || type.isBlank()) {
            type = RemoteKnowledgeType.RAGFLOW.getValue();
        } else {
            type = type.trim();
        }
        adapterRegistry.requireSupported(type);
        return type;
    }

    /**
     * 连通性字段是否变化。坏密文时只要提交了新 apiKey 即视为变更。
     */
    private boolean connectivityChanged(RemoteKnowledgeConnectionRecord previous,
                                        RemoteKnowledgeConnection next,
                                        String nextType,
                                        boolean apiKeyProvided) {
        if (!Objects.equals(previous.getName(), next.getName())) {
            return true;
        }
        if (!Objects.equals(previous.getType(), nextType)) {
            return true;
        }
        if (!Objects.equals(previous.getBaseUrl(), next.getBaseUrl())) {
            return true;
        }
        if (previous.isEnabled() != next.isEnabled()) {
            return true;
        }
        if (!apiKeyProvided) {
            return false;
        }
        String previousPlain = decryptApiKeyOrNull(previous.getApiKey());
        if (previousPlain == null) {
            // 旧密文不可读：带新钥视为换钥修复
            return true;
        }
        return !Objects.equals(previousPlain, next.getApiKey());
    }

    private String decryptApiKeyOrNull(String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return null;
        }
        try {
            return crypto.decrypt(cipher);
        } catch (VastCortexCryptoException ex) {
            return null;
        }
    }

    private void replaceProjects(String knowledgeId, List<String> projects) {
        projectMapper.delete(Wrappers.<KnowledgeProject>lambdaQuery()
                .eq(KnowledgeProject::getKnowledgeId, knowledgeId));
        if (projects == null || projects.isEmpty()) {
            return;
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : projects) {
            if (raw != null && !raw.isBlank()) {
                unique.add(raw.trim());
            }
        }
        for (String projectName : unique) {
            projectMapper.insert(new KnowledgeProject(knowledgeId, projectName));
        }
    }

    private void requireKnownProjects(List<String> projects) {
        if (projects == null) {
            return;
        }
        for (String raw : projects) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (projectMapper.projectExists(raw.trim()) == 0) {
                throw new VastCortexBadRequestException(UNKNOWN_PROJECT + raw.trim());
            }
        }
    }

    static final class UpdateOutcome {
        final RemoteKnowledgeConnection connection;
        final boolean connectivityChanged;

        UpdateOutcome(RemoteKnowledgeConnection connection, boolean connectivityChanged) {
            this.connection = connection;
            this.connectivityChanged = connectivityChanged;
        }
    }
}
