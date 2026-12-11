package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.entity.ModelConfigRecord;
import cn.com.vastbase.vastcortex.llm.mapper.ModelConfigMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link ModelConfigService} 默认实现：领域/表行转换（原 ModelConfigRepository 逻辑上移）。
 * upsert 为 Service 编排的 UPDATE-then-INSERT（H2 不支持 ON CONFLICT，设计 D3）。
 */
@Service
public class ModelConfigServiceImpl implements ModelConfigService {

    private final ModelConfigMapper mapper;
    private final LlmCryptoService crypto;

    public ModelConfigServiceImpl(ModelConfigMapper mapper, LlmCryptoService crypto) {
        this.mapper = mapper;
        this.crypto = crypto;
    }

    @Override
    public List<ModelConfig> findAll() {
        return toDomain(mapper.selectList(Wrappers.<ModelConfigRecord>lambdaQuery()
                .orderByAsc(ModelConfigRecord::getModelType)
                .orderByAsc(ModelConfigRecord::getName)));
    }

    @Override
    public List<ModelConfig> findByModelType(ModelType modelType) {
        return toDomain(mapper.selectList(Wrappers.<ModelConfigRecord>lambdaQuery()
                .eq(ModelConfigRecord::getModelType, modelType.configValue())
                .orderByAsc(ModelConfigRecord::getName)));
    }

    @Override
    public List<ModelConfig> findByProviderId(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            return List.of();
        }
        return toDomain(mapper.selectList(Wrappers.<ModelConfigRecord>lambdaQuery()
                .eq(ModelConfigRecord::getProviderId, providerId)));
    }

    @Override
    public Optional<ModelConfig> findById(String id) {
        return Optional.ofNullable(toDomain(mapper.selectById(id)));
    }

    @Override
    public List<ModelConfig> findByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                continue;
            }
            if (!cleaned.contains(id)) {
                cleaned.add(id);
            }
        }
        if (cleaned.isEmpty()) {
            return List.of();
        }
        return toDomain(mapper.selectList(Wrappers.<ModelConfigRecord>lambdaQuery()
                .in(ModelConfigRecord::getId, cleaned)));
    }

    @Override
    public boolean existsById(String id) {
        return mapper.selectCount(Wrappers.<ModelConfigRecord>lambdaQuery()
                .eq(ModelConfigRecord::getId, id)) > 0;
    }

    @Override
    public void save(ModelConfig config) {
        ModelConfigRecord row = toRecord(config);
        int updated = mapper.updateById(row);
        if (updated == 0) {
            mapper.insert(row);
        }
    }

    @Override
    public void deleteById(String id) {
        mapper.deleteById(id);
    }

    @Override
    public void updateProbe(String id, ProbeWriteDecision decision) {
        mapper.update(null, Wrappers.<ModelConfigRecord>lambdaUpdate()
                .set(ModelConfigRecord::getProbeStatus, decision.getStatus().name())
                .set(ModelConfigRecord::getProbeSummary, decision.getSummaryJson())
                .set(ModelConfigRecord::getProbeMessage, decision.getMessage())
                .set(ModelConfigRecord::getProbeFailures, decision.getFailures())
                .set(ModelConfigRecord::getLastProbeAt, decision.getLastProbeAt())
                .set(ModelConfigRecord::getLastOkAt, decision.getLastOkAt())
                .eq(ModelConfigRecord::getId, id));
    }

    private List<ModelConfig> toDomain(List<ModelConfigRecord> rows) {
        List<ModelConfig> out = new ArrayList<>(rows.size());
        for (ModelConfigRecord row : rows) {
            ModelConfig domain = toDomain(row);
            if (domain != null) {
                out.add(domain);
            }
        }
        return out;
    }

    private ModelConfig toDomain(ModelConfigRecord row) {
        if (row == null) {
            return null;
        }
        ModelType type = ModelType.fromString(row.getModelType());
        Map<String, Object> cfg = JsonUtils.parseJsonObject(row.getConfig());
        ModelConfig config = new ModelConfig(
                row.getId(),
                row.getName(),
                type,
                stringVal(cfg, "baseUrl"),
                crypto.decrypt(row.getApiKey()),
                stringVal(cfg, "model"),
                doubleVal(cfg, "temperature"),
                intVal(cfg, "dimensions"));
        config.setPathStyle(PathStyle.fromString(stringVal(cfg, "pathStyle")));
        if (type.isChat()) {
            Integer window = intVal(cfg, "contextWindowTokens");
            if (window != null && window > 0) {
                config.setContextWindowTokens(window);
            }
        }
        if (type == ModelType.OCR) {
            // 存量无 ocrStyle 保持 null：runtime 不下发 url；resolveOcrStyle 运行时默认 openai
            config.setOcrStyle(OcrStyle.fromString(stringVal(cfg, "ocrStyle")));
            String field = stringVal(cfg, "multipartField");
            config.setMultipartField(field.isBlank() ? null : field);
        }
        config.setProviderId(row.getProviderId());
        config.setVision(row.isVision());
        config.setEnabled(row.isEnabled());
        ConnectionProbeFields fields = config.getProbe();
        if (row.getProbeStatus() != null) {
            fields.setProbeStatus(ProbeStatus.fromString(row.getProbeStatus()));
        }
        fields.setProbeSummary(row.getProbeSummary());
        fields.setProbeMessage(row.getProbeMessage());
        fields.setProbeFailures(row.getProbeFailures() == null ? 0 : row.getProbeFailures());
        fields.setLastProbeAt(row.getLastProbeAt());
        fields.setLastOkAt(row.getLastOkAt());
        return config;
    }

    private ModelConfigRecord toRecord(ModelConfig config) {
        ModelType type = config.getModelType() == null ? ModelType.CHAT : config.getModelType();
        ModelConfigRecord row = new ModelConfigRecord();
        row.setId(config.getId());
        row.setName(nullToEmpty(config.getName()));
        row.setModelType(type.configValue());
        row.setConfig(toConfigJson(config));
        row.setApiKey(crypto.encrypt(config.getApiKey()));
        row.setProviderId(blankToNull(config.getProviderId()));
        row.setVision(config.isVision());
        row.setEnabled(config.isEnabled());
        row.setUpdatedAt(Instant.now());
        return row;
    }

    private static String toConfigJson(ModelConfig config) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("baseUrl", nullToEmpty(config.getBaseUrl()));
        map.put("model", nullToEmpty(config.getModel()));
        if (config.getPathStyle() != PathStyle.AUTO) {
            map.put("pathStyle", config.getPathStyle().configValue());
        }
        ModelType type = config.getModelType() == null ? ModelType.CHAT : config.getModelType();
        if (type.isChat()) {
            map.put("temperature", config.getTemperature() == null ? 0.0d : config.getTemperature());
            Integer window = config.getContextWindowTokens();
            if (window != null && window > 0) {
                map.put("contextWindowTokens", window);
            }
        }
        if (type == ModelType.EMBEDDING
                && config.getDimensions() != null
                && config.getDimensions() > 0) {
            map.put("dimensions", config.getDimensions());
        }
        if (type == ModelType.OCR) {
            if (config.getOcrStyle() != null) {
                map.put("ocrStyle", config.getOcrStyle().configValue());
            }
            // 与 ocrStyle 解耦落盘，避免 openai↔multipart 往返丢失自定义字段名
            String field = config.getMultipartField();
            if (field != null && !field.isBlank()
                    && !OcrStyle.DEFAULT_MULTIPART_FIELD.equals(field.trim())) {
                map.put("multipartField", field.trim());
            }
        }
        return JsonUtils.toJson(map);
    }

    private static String stringVal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? "" : v.toString();
    }

    private static Double doubleVal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer intVal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
