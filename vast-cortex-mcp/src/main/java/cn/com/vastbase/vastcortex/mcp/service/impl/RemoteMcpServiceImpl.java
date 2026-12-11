package cn.com.vastbase.vastcortex.mcp.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.client.McpClient;
import cn.com.vastbase.vastcortex.mcp.event.RemoteMcpChangedEvent;
import cn.com.vastbase.vastcortex.mcp.entity.McpProject;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.entity.RemoteMcpEndpointRecord;
import cn.com.vastbase.vastcortex.mcp.mapper.McpProjectMapper;
import cn.com.vastbase.vastcortex.mcp.mapper.RemoteMcpEndpointMapper;
import cn.com.vastbase.vastcortex.mcp.probe.RemoteMcpProbeService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原 RemoteMcpRepository 逻辑（默认值、加解密、覆盖式项目替换）全部上移至此（设计 D3）。
 */
@Service
public class RemoteMcpServiceImpl implements RemoteMcpService {

    private static final String UNKNOWN_PROJECT = "unknown project: ";

    private static final String INVALID_HEADERS_JSON = "mcp headers must be a JSON object";
    private static final ObjectMapper HEADERS_JSON = new ObjectMapper();

    private final RemoteMcpEndpointMapper mapper;
    private final McpProjectMapper projectMapper;
    private final LlmCryptoService crypto;
    private final ConfigRevisionService configRevisionService;
    private final RemoteMcpProbeService probeService;
    private final McpClient mcpClient;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * get(id) 热路径缓存：批量 verify 同一 endpointId 时避免反复 select + 解密。
     * 与 {@link ConfigRevisionService#current()} 对齐；写路径显式清空。
     */
    private final ConcurrentHashMap<String, CachedEndpoint> getCache = new ConcurrentHashMap<>();
    private volatile long getCacheRevision = -1L;

    public RemoteMcpServiceImpl(RemoteMcpEndpointMapper mapper,
                                McpProjectMapper projectMapper,
                                LlmCryptoService crypto,
                                ConfigRevisionService configRevisionService,
                                RemoteMcpProbeService probeService,
                                McpClient mcpClient,
                                ApplicationEventPublisher eventPublisher) {
        this.mapper = mapper;
        this.projectMapper = projectMapper;
        this.crypto = crypto;
        this.configRevisionService = configRevisionService;
        this.probeService = probeService;
        this.mcpClient = mcpClient;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public List<RemoteMcpEndpoint> list() {
        List<RemoteMcpEndpoint> rows = listQuiet();
        probeService.probeEnabledAllAsync();
        return rows;
    }

    @Override
    public List<RemoteMcpEndpoint> listEnabled() {
        return toDomain(mapper.selectList(Wrappers.<RemoteMcpEndpointRecord>lambdaQuery()
                .eq(RemoteMcpEndpointRecord::getStatus, McpDefaults.STATUS_ENABLED)
                .orderByAsc(RemoteMcpEndpointRecord::getName)));
    }

    @Override
    public List<RemoteMcpEndpoint> listQuiet() {
        return toDomain(mapper.selectList(Wrappers.<RemoteMcpEndpointRecord>lambdaQuery()
                .orderByAsc(RemoteMcpEndpointRecord::getName)));
    }

    @Override
    public RemoteMcpEndpoint get(String id) {
        syncGetCacheRevision();
        CachedEndpoint hit = getCache.get(id);
        if (hit != null) {
            return hit.endpoint;
        }
        RemoteMcpEndpointRecord row = mapper.selectById(id);
        if (row == null) {
            throw new VastCortexNotFoundException("remote mcp endpoint not found");
        }
        RemoteMcpEndpoint endpoint = row.toDomain(crypto);
        getCache.put(id, new CachedEndpoint(endpoint));
        return endpoint;
    }

    @Override
    public RemoteMcpEndpoint requireEnabledByName(String name) {
        if (name == null || name.isBlank()) {
            throw new VastCortexBadRequestException("mcp name is blank");
        }
        String trimmed = name.trim();
        List<RemoteMcpEndpointRecord> rows = mapper.selectList(Wrappers.<RemoteMcpEndpointRecord>lambdaQuery()
                .eq(RemoteMcpEndpointRecord::getName, trimmed)
                .eq(RemoteMcpEndpointRecord::getStatus, McpDefaults.STATUS_ENABLED));
        if (rows == null || rows.isEmpty()) {
            throw new VastCortexBadRequestException("mcp not enabled: " + trimmed);
        }
        if (rows.size() > 1) {
            throw new VastCortexBadRequestException("mcp name is ambiguous: " + trimmed);
        }
        return rows.get(0).toDomain(crypto);
    }

    @Override
    public RemoteMcpEndpoint create(RemoteMcpEndpoint endpoint) {
        RemoteMcpEndpoint saved = insert(endpoint);
        bumpConfigRevision();
        probeService.probeOneAsync(saved.getId());
        return saved;
    }

    @Override
    public RemoteMcpEndpoint update(RemoteMcpEndpoint endpoint) {
        RemoteMcpEndpoint previous = get(endpoint.getId());
        RemoteMcpEndpoint saved = doUpdate(endpoint);
        mcpClient.invalidate(saved.getId());
        if (connectionChanged(previous, saved)) {
            publishChanged(saved.getId(), previous.getName(), saved.getName());
        }
        bumpConfigRevision();
        probeService.probeOneAsync(saved.getId());
        return saved;
    }

    @Override
    @Transactional
    public void delete(String id) {
        RemoteMcpEndpoint existing = get(id);
        // 关联行在应用层显式清理，不依赖库内外键级联
        projectMapper.delete(Wrappers.<McpProject>lambdaQuery().eq(McpProject::getMcpId, id));
        int deleted = mapper.deleteById(id);
        if (deleted == 0) {
            throw new VastCortexNotFoundException("remote mcp endpoint not found");
        }
        mcpClient.invalidate(id);
        publishChanged(existing.getId(), existing.getName(), existing.getName());
        bumpConfigRevision();
    }

    @Override
    public void refreshProbe(String id) {
        get(id);
        probeService.probeOneAsync(id);
    }

    @Override
    public List<String> listProjects(String id) {
        get(id);
        List<String> projects = new ArrayList<>();
        for (McpProject row : projectMapper.selectList(Wrappers.<McpProject>lambdaQuery()
                .eq(McpProject::getMcpId, id)
                .orderByAsc(McpProject::getProjectName))) {
            projects.add(row.getProjectName());
        }
        return projects;
    }

    @Override
    public Map<String, List<String>> listProjectAnnotations() {
        Map<String, List<String>> byMcp = new LinkedHashMap<>();
        for (McpProject row : projectMapper.selectList(Wrappers.<McpProject>lambdaQuery()
                .orderByAsc(McpProject::getMcpId)
                .orderByAsc(McpProject::getProjectName))) {
            byMcp.computeIfAbsent(row.getMcpId(), k -> new ArrayList<>()).add(row.getProjectName());
        }
        return byMcp;
    }

    @Override
    @Transactional
    public void saveProjects(String id, List<String> projects) {
        get(id);
        requireKnownProjects(projects);
        replaceProjects(id, projects);
        bumpConfigRevision();
    }

    private void publishChanged(String id, String previousName, String name) {
        eventPublisher.publishEvent(new RemoteMcpChangedEvent(this, id, previousName, name));
    }

    /** 只影响已打开连接的字段。改备注不拆共享 Toolkit 上的 client。 */
    private static boolean connectionChanged(RemoteMcpEndpoint previous, RemoteMcpEndpoint saved) {
        if (!sameText(previous.getName(), saved.getName())) {
            return true;
        }
        if (!sameText(previous.getEndpoint(), saved.getEndpoint())) {
            return true;
        }
        if (!sameText(previous.getProtocol(), saved.getProtocol())) {
            return true;
        }
        if (!sameText(previous.getHeaders(), saved.getHeaders())) {
            return true;
        }
        if (!sameText(previous.getApiKey(), saved.getApiKey())) {
            return true;
        }
        if (previous.getTimeout() != saved.getTimeout()) {
            return true;
        }
        return !sameText(previous.getStatus(), saved.getStatus());
    }

    private static boolean sameText(String left, String right) {
        String normalizedLeft = left == null ? "" : left;
        String normalizedRight = right == null ? "" : right;
        return normalizedLeft.equals(normalizedRight);
    }

    private void bumpConfigRevision() {
        clearGetCache();
        configRevisionService.increment();
    }

    private void syncGetCacheRevision() {
        long rev = configRevisionService.current();
        if (rev != getCacheRevision) {
            getCache.clear();
            getCacheRevision = rev;
        }
    }

    private void clearGetCache() {
        getCache.clear();
        getCacheRevision = -1L;
    }

    private static final class CachedEndpoint {
        private final RemoteMcpEndpoint endpoint;

        private CachedEndpoint(RemoteMcpEndpoint endpoint) {
            this.endpoint = endpoint;
        }
    }

    private List<RemoteMcpEndpoint> toDomain(List<RemoteMcpEndpointRecord> rows) {
        List<RemoteMcpEndpoint> out = new ArrayList<>(rows.size());
        for (RemoteMcpEndpointRecord row : rows) {
            out.add(row.toDomain(crypto));
        }
        return out;
    }

    private RemoteMcpEndpoint insert(RemoteMcpEndpoint endpoint) {
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        applyDefaults(endpoint);
        RemoteMcpEndpointRecord row = RemoteMcpEndpointRecord.of(endpoint, crypto);
        row.setId(id);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        endpoint.setId(id);
        return endpoint;
    }

    private RemoteMcpEndpoint doUpdate(RemoteMcpEndpoint endpoint) {
        RemoteMcpEndpointRecord existing = mapper.selectById(endpoint.getId());
        if (existing == null) {
            throw new VastCortexNotFoundException("remote mcp endpoint not found");
        }
        applyDefaults(endpoint);
        // apiKey 留空 = 保留库内现值（现值密文直接复用，领域侧回填明文）
        RemoteMcpEndpointRecord row = RemoteMcpEndpointRecord.of(endpoint, crypto);
        if (row.getApiKey() == null) {
            row.setApiKey(existing.getApiKey());
            endpoint.setApiKey(existing.toDomain(crypto).getApiKey());
        }
        row.setUpdatedAt(Instant.now());
        mapper.updateById(row);
        return endpoint;
    }

    private static void applyDefaults(RemoteMcpEndpoint endpoint) {
        endpoint.setProtocol(McpDefaults.protocolOrDefault(endpoint.getProtocol()));
        endpoint.setStatus(McpDefaults.statusOrDefault(endpoint.getStatus()));
        endpoint.setTimeout(McpDefaults.timeoutOrDefault(endpoint.getTimeout()));
        endpoint.setDescription(McpDefaults.descriptionOrNull(endpoint.getDescription()));
        String headers = blankToNull(endpoint.getHeaders());
        requireValidHeadersJson(headers);
        endpoint.setHeaders(headers);
    }

    /**
     * 拒绝畸形 headers：调用侧若走容错 parse 会静默变空 Map，登记时必须显式校验，
     * 避免认证头被无声丢弃。
     */
    private static void requireValidHeadersJson(String headers) {
        if (headers == null) {
            return;
        }
        try {
            JsonNode node = HEADERS_JSON.readTree(headers.trim());
            if (node == null || !node.isObject()) {
                throw new VastCortexBadRequestException(INVALID_HEADERS_JSON);
            }
        } catch (VastCortexBadRequestException e) {
            throw e;
        } catch (Exception e) {
            throw new VastCortexBadRequestException(INVALID_HEADERS_JSON);
        }
    }

    /** 覆盖式写入标注；空列表即清空。事务由 saveProjects 提供。 */
    private void replaceProjects(String mcpId, List<String> projects) {
        projectMapper.delete(Wrappers.<McpProject>lambdaQuery().eq(McpProject::getMcpId, mcpId));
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
            projectMapper.insert(new McpProject(mcpId, projectName));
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

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
