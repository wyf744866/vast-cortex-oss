package cn.com.vastbase.vastcortex.common.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 运行时动态配置行（对齐表 {@code vast_cortex.vc_runtime_setting}，场景级 KV）：
 * 一行 = 一个场景的配置集合（{@code scope} 如 {@code knowledge.qa}，
 * {@code value} 为场景 POJO 的 JSON）。
 * <p>
 * JSON 内缺字段 = null = 跟随环境变量默认；新增配置项只加代码字段，零 DDL。
 * 表跨域通用（scope 带域前缀）。upsert 为 Service 编排的 UPDATE-then-INSERT
 * （H2 不支持 ON CONFLICT）。
 */
@TableName(value = "vc_runtime_setting", autoResultMap = true)
public class RuntimeSetting {

    /** 场景键（域.场景），如 {@code knowledge.qa}。 */
    @TableId(type = IdType.INPUT)
    private String scope;

    /** 场景配置集合 JSON（camelCase，与 API 字段一致）。 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String value;

    private Instant updatedAt;

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}