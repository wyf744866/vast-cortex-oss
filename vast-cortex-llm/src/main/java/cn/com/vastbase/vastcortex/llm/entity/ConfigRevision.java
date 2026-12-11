package cn.com.vastbase.vastcortex.llm.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 配置版本单行（vc_config_revision，固定 id=1，Flyway 种子）。
 */
@TableName("vc_config_revision")
public class ConfigRevision {

    @TableId(type = IdType.INPUT)
    private Integer id;

    private Long revision;

    public ConfigRevision() {
    }

    public ConfigRevision(Integer id, Long revision) {
        this.id = id;
        this.revision = revision;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Long getRevision() {
        return revision;
    }

    public void setRevision(Long revision) {
        this.revision = revision;
    }
}
