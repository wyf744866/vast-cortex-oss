package cn.com.vastbase.vastcortex.evaluation.service.impl;

import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationConnectionRecord;
import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationProject;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationConnectionMapper;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationProjectMapper;
import cn.com.vastbase.vastcortex.evaluation.probe.EvaluationProbeService;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * {@link EvaluationService} 默认实现。原 EvaluationRepository 逻辑
 * （type 校验、secretKey 加解密、projects 附着与覆盖式替换）全部上移至此（设计 D3）。
 */
@Service
public class EvaluationServiceImpl implements EvaluationService {

    private static final String NAME_REQUIRED = "evaluation name is required";
    private static final String BASE_URL_REQUIRED = "evaluation baseUrl is required";
    private static final String SECRET_REQUIRED = "secretKey is required";
    private static final String TYPE_REQUIRED = "evaluation type must be langfuse";
    private static final String UNKNOWN_PROJECT = "unknown api key project name";
    private static final String PROJECT_ALREADY_BOUND =
            "project already bound to another enabled evaluation";

    private final EvaluationConnectionMapper mapper;
    private final EvaluationProjectMapper projectMapper;
    private final LlmCryptoService crypto;
    private final ApiKeyService apiKeyService;
    private final ConfigRevisionService configRevisionService;
    private final EvaluationProbeService probeService;

    public EvaluationServiceImpl(EvaluationConnectionMapper mapper,
                                 EvaluationProjectMapper projectMapper,
                                 LlmCryptoService crypto,
                                 ApiKeyService apiKeyService,
                                 ConfigRevisionService configRevisionService,
                                 EvaluationProbeService probeService) {
        this.mapper = mapper;
        this.projectMapper = projectMapper;
        this.crypto = crypto;
        this.apiKeyService = apiKeyService;
        this.configRevisionService = configRevisionService;
        this.probeService = probeService;
    }

    @Override
    public List<EvaluationConnection> list() {
        List<EvaluationConnection> rows = listQuiet();
        probeService.probeEnabledAllAsync();
        return rows;
    }

    @Override
    public List<EvaluationConnection> listQuiet() {
        return attachProjects(toDomain(mapper.selectList(Wrappers.<EvaluationConnectionRecord>lambdaQuery()
                .orderByAsc(EvaluationConnectionRecord::getName))));
    }

    @Override
    public List<EvaluationConnection> listEnabledForProject(String projectName) {
        if (projectName == null || projectName.isBlank()) {
            return new ArrayList<>();
        }
        return attachProjects(toDomain(mapper.listEnabledForProject(projectName.trim())));
    }

    @Override
    public boolean hasProjectBinding(String projectName) {
        if (projectName == null || projectName.isBlank()) {
            return false;
        }
        return projectMapper.countBindingForProject(projectName.trim()) > 0;
    }

    @Override
    public EvaluationConnection get(String id) {
        EvaluationConnectionRecord row = mapper.selectById(id);
        if (row == null) {
            throw new VastCortexNotFoundException("evaluation connection not found");
        }
        EvaluationConnection domain = row.toDomain(crypto);
        domain.setProjects(listProjects(id));
        return domain;
    }

    @Override
    public EvaluationConnection create(EvaluationConnection connection) {
        requireNameAndUrl(connection);
        if (connection.getSecretKey() == null || connection.getSecretKey().isBlank()) {
            throw new VastCortexBadRequestException(SECRET_REQUIRED);
        }
        List<String> projects = normalizeProjects(connection.getProjects());
        connection.setProjects(projects);
        validateProjectsExist(projects);
        if (connection.isEnabled()) {
            assertNoOtherEnabledBinding(projects, null);
        }
        EvaluationConnection saved = insert(connection);
        configRevisionService.increment();
        probeService.probeOneAsync(saved.getId());
        return saved;
    }

    @Override
    public EvaluationConnection update(EvaluationConnection connection) {
        requireNameAndUrl(connection);
        List<String> projects = normalizeProjects(connection.getProjects());
        connection.setProjects(projects);
        validateProjectsExist(projects);
        if (connection.isEnabled()) {
            assertNoOtherEnabledBinding(projects, connection.getId());
        }
        EvaluationConnection saved = doUpdate(connection);
        configRevisionService.increment();
        probeService.probeOneAsync(saved.getId());
        return saved;
    }

    @Override
    @Transactional
    public void delete(String id) {
        // 关联行在应用层显式清理，不依赖库内外键级联
        projectMapper.delete(Wrappers.<EvaluationProject>lambdaQuery()
                .eq(EvaluationProject::getEvaluationId, id));
        int deleted = mapper.deleteById(id);
        if (deleted == 0) {
            throw new VastCortexNotFoundException("evaluation connection not found");
        }
        configRevisionService.increment();
    }

    @Override
    public void refreshProbe(String id) {
        get(id);
        probeService.probeOneAsync(id);
    }

    private List<EvaluationConnection> toDomain(List<EvaluationConnectionRecord> rows) {
        List<EvaluationConnection> out = new ArrayList<>(rows.size());
        for (EvaluationConnectionRecord row : rows) {
            out.add(row.toDomain(crypto));
        }
        return out;
    }

    private List<EvaluationConnection> attachProjects(List<EvaluationConnection> rows) {
        for (EvaluationConnection row : rows) {
            row.setProjects(listProjects(row.getId()));
        }
        return rows;
    }

    private EvaluationConnection insert(EvaluationConnection connection) {
        String type = requireSupportedType(connection.getType());
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        EvaluationConnectionRecord row = EvaluationConnectionRecord.of(connection, crypto);
        row.setId(id);
        row.setType(type);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        connection.setId(id);
        connection.setType(type);
        replaceProjects(id, connection.getProjects());
        connection.setProjects(listProjects(id));
        return connection;
    }

    private EvaluationConnection doUpdate(EvaluationConnection connection) {
        EvaluationConnectionRecord existing = mapper.selectById(connection.getId());
        if (existing == null) {
            throw new VastCortexNotFoundException("evaluation connection not found");
        }
        String type = requireSupportedType(connection.getType());
        // secretKey 留空 = 保留库内现值（密文复用，领域侧回填明文）
        EvaluationConnectionRecord row = EvaluationConnectionRecord.of(connection, crypto);
        if (row.getSecretKey() == null) {
            row.setSecretKey(existing.getSecretKey());
            connection.setSecretKey(existing.toDomain(crypto).getSecretKey());
        }
        row.setType(type);
        row.setUpdatedAt(Instant.now());
        mapper.updateById(row);
        connection.setType(type);
        replaceProjects(connection.getId(), connection.getProjects());
        connection.setProjects(listProjects(connection.getId()));
        return connection;
    }

    /** 覆盖式写入标注；空列表即清空。事务由 create/update 提供。 */
    private void replaceProjects(String evaluationId, List<String> projects) {
        projectMapper.delete(Wrappers.<EvaluationProject>lambdaQuery()
                .eq(EvaluationProject::getEvaluationId, evaluationId));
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
            projectMapper.insert(new EvaluationProject(evaluationId, projectName));
        }
    }

    private List<String> listProjects(String evaluationId) {
        return projectMapper.selectList(Wrappers.<EvaluationProject>lambdaQuery()
                        .eq(EvaluationProject::getEvaluationId, evaluationId)
                        .orderByAsc(EvaluationProject::getProjectName))
                .stream().map(EvaluationProject::getProjectName).toList();
    }

    private static String requireSupportedType(String type) {
        if (type == null || type.isBlank()) {
            return EvaluationConnection.TYPE_LANGFUSE;
        }
        String normalized = type.trim();
        if (!EvaluationConnection.TYPE_LANGFUSE.equals(normalized)) {
            throw new VastCortexBadRequestException(TYPE_REQUIRED);
        }
        return normalized;
    }

    private void validateProjectsExist(List<String> projects) {
        for (String projectName : projects) {
            if (!apiKeyService.existsByName(projectName)) {
                throw new VastCortexBadRequestException(UNKNOWN_PROJECT + ": " + projectName);
            }
        }
    }

    private void assertNoOtherEnabledBinding(List<String> projects, String excludeEvaluationId) {
        for (String projectName : projects) {
            Optional<String> other = projectMapper.findOtherEnabledIdBoundToProject(
                    projectName, excludeEvaluationId);
            if (other.isPresent()) {
                throw new VastCortexBadRequestException(PROJECT_ALREADY_BOUND + ": " + projectName);
            }
        }
    }

    private static List<String> normalizeProjects(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String item : raw) {
            if (item == null || item.isBlank()) {
                continue;
            }
            unique.add(item.trim());
        }
        return new ArrayList<>(unique);
    }

    private static void requireNameAndUrl(EvaluationConnection connection) {
        if (connection.getName() == null || connection.getName().isBlank()) {
            throw new VastCortexBadRequestException(NAME_REQUIRED);
        }
        if (connection.getBaseUrl() == null || connection.getBaseUrl().isBlank()) {
            throw new VastCortexBadRequestException(BASE_URL_REQUIRED);
        }
    }
}
