package cn.com.vastbase.vastcortex.rag.corpus.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 读写 {@code chunk_policy_params} 中的 {@code chunkPresetId}。
 * 不新增列：缺键视为 {@link ChunkPresetId#GENERAL}；写入未知值拒绝。
 */
public final class ChunkPresetSupport {

    /** {@code chunk_policy_params} JSON 对象中的约定键。 */
    public static final String PARAM_KEY = "chunkPresetId";

    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private ChunkPresetSupport() {
    }

    /**
     * 校验调用方提交的预设。空白或未知值抛 {@link VastCortexBadRequestException}。
     */
    public static ChunkPresetId requireValid(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new VastCortexBadRequestException("chunkPresetId is required");
        }
        String wire = raw.trim().toLowerCase();
        for (ChunkPresetId id : ChunkPresetId.values()) {
            if (id.wire().equals(wire)) {
                return id;
            }
        }
        throw new VastCortexBadRequestException("未知分块预设: " + raw.trim());
    }

    /**
     * 从参数 JSON 解析预设。缺键、空白或空 JSON 为 {@link ChunkPresetId#GENERAL}；
     * 键存在但不是六套之一则拒绝（入库失败原因）。
     */
    public static ChunkPresetId resolveOrGeneral(String paramsJson) {
        String raw = readRaw(paramsJson);
        if (raw == null) {
            return ChunkPresetId.GENERAL;
        }
        return requireValid(raw);
    }

    /**
     * 读出原始 wire。缺键返回 null。非法 JSON 视为缺键。非字符串值按文本保留，供详情回显。
     */
    public static String readRaw(String paramsJson) {
        Map<String, Object> map = lenientMap(paramsJson);
        Object value = map.get(PARAM_KEY);
        if (value == null) {
            return null;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return null;
        }
        return text;
    }

    /**
     * 详情回显：BUNDLED 为 null；MANAGED 缺省 {@code general}，已写入的原值原样返回（含非法存量）。
     */
    public static String detailWire(CorpusOrigin origin, String paramsJson) {
        if (origin != CorpusOrigin.MANAGED) {
            return null;
        }
        String raw = readRaw(paramsJson);
        if (raw == null) {
            return ChunkPresetId.GENERAL.wire();
        }
        return raw;
    }

    /**
     * 把预设写入参数 JSON，保留其它键。非对象 JSON 拒绝。
     */
    public static String write(String paramsJson, ChunkPresetId preset) {
        Objects.requireNonNull(preset, "preset");
        Map<String, Object> map = strictMap(paramsJson);
        map.put(PARAM_KEY, preset.wire());
        return JsonUtils.toJson(map);
    }

    /**
     * 除预设键以外的策略是否变化。仅改 {@code chunkPresetId} 不算结构变化，不因此标 indexStale。
     */
    public static boolean changesIndexStructure(ChunkPolicy before, ChunkPolicy after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        if (before.type() != after.type()) {
            return true;
        }
        return !Objects.equals(paramsWithoutPreset(before.paramsJson()), paramsWithoutPreset(after.paramsJson()));
    }

    private static String paramsWithoutPreset(String paramsJson) {
        Map<String, Object> map = lenientMap(paramsJson);
        map.remove(PARAM_KEY);
        if (map.isEmpty()) {
            return null;
        }
        return JsonUtils.toJson(map);
    }

    private static Map<String, Object> strictMap(String paramsJson) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        LinkedHashMap<String, Object> parsed = JsonUtils.fromJson(paramsJson, MAP_TYPE);
        if (parsed == null) {
            throw new VastCortexBadRequestException("chunkPolicyParams 不是合法 JSON 对象");
        }
        return new LinkedHashMap<>(parsed);
    }

    private static Map<String, Object> lenientMap(String paramsJson) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        LinkedHashMap<String, Object> parsed = JsonUtils.fromJson(paramsJson, MAP_TYPE);
        if (parsed == null) {
            return new LinkedHashMap<>();
        }
        return new LinkedHashMap<>(parsed);
    }
}
