package cn.com.vastbase.vastcortex.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * API Key 行（vc_api_key）。旧列表 record 不含明文；实体化后 {@link #keyPlain} 随行加载，
 * 列表/矩阵等展示路径不得把它带出（设计 D3：明文只在创建与取回路径出现）。
 */
@TableName("vc_api_key")
public class ApiKeyRecord {

    @TableId(type = IdType.INPUT)
    private String id;

    private String name;

    private String keyPrefix;

    /** 明文 Key（key_plain）。仅创建、按 id 取回、按明文校验路径读写。 */
    private String keyPlain;

    private Instant createdAt;

    public ApiKeyRecord() {
    }

    /** 列表视图构造（不含明文）。 */
    public ApiKeyRecord(String id, String name, String keyPrefix, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.keyPrefix = keyPrefix;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public String getKeyPlain() {
        return keyPlain;
    }

    public void setKeyPlain(String keyPlain) {
        this.keyPlain = keyPlain;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
