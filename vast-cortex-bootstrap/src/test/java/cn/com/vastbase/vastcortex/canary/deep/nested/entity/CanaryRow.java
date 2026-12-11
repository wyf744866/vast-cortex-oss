package cn.com.vastbase.vastcortex.canary.deep.nested.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 基建验收用金丝雀行（仅测试源集）：@TableName 不带 schema 前缀，
 * schema 由 mybatis-plus.global-config.db-config.schema 统一补。
 */
@TableName("canary_row")
public class CanaryRow {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String name;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
