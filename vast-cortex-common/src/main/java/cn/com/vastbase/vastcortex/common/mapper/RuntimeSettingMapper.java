package cn.com.vastbase.vastcortex.common.mapper;

import cn.com.vastbase.vastcortex.common.entity.RuntimeSetting;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * {@code vc_runtime_setting} 表访问（场景级 KV，如 knowledge.qa）。
 * upsert 由 Service 以 UPDATE-then-INSERT 编排（H2 不支持 ON CONFLICT）。
 */
public interface RuntimeSettingMapper extends BaseMapper<RuntimeSetting> {
}