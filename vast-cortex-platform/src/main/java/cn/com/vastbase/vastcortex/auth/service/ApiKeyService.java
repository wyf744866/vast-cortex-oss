package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;

import java.util.List;

/**
 * API Key 管理与校验。
 */
public interface ApiKeyService {

    List<ApiKeyRecord> list();

    /**
     * 项目名（{@code vc_api_key.name}）是否已存在。
     */
    boolean existsByName(String name);

    /**
     * 创建 Key；落库明文，供控制台回看。
     */
    CreatedApiKey create(String name);

    void delete(String id);

    /**
     * 按 id 查询完整明文；不存在抛未找到。
     */
    CreatedApiKey get(String id);

    /**
     * 按 id 只投影项目名，不读取 {@code key_plain}。不存在或名为空时返回 {@code null}。
     */
    String findNameById(String id);

    /**
     * 校验明文 API Key；无效抛 {@link VastCortexErrorCode#API_KEY_UNAUTHORIZED}。
     * 返回该 Key 记录（id / 项目名 name / 前缀），供审计写入。
     */
    ApiKeyRecord requireValid(String presentedPlainKey);

    final class CreatedApiKey {
        private final String id;
        private final String name;
        private final String keyPrefix;
        private final String plainKey;

        public CreatedApiKey(String id, String name, String keyPrefix, String plainKey) {
            this.id = id;
            this.name = name;
            this.keyPrefix = keyPrefix;
            this.plainKey = plainKey;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getKeyPrefix() {
            return keyPrefix;
        }

        public String getPlainKey() {
            return plainKey;
        }
    }
}
