package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.ProjectInferenceOverride;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * vc_project_inference_override 表访问（复合主键，无 @TableId：全部走 Wrapper）。
 * upsert 由 Service 编排 UPDATE-then-INSERT（设计 D3）。
 */
public interface ProjectInferenceOverrideMapper extends BaseMapper<ProjectInferenceOverride> {
}
