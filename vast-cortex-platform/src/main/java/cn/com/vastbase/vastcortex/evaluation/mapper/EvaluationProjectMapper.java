package cn.com.vastbase.vastcortex.evaluation.mapper;

import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationProject;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.Optional;

/**
 * vc_evaluation_project 关联表访问（复合主键，全 Wrapper / XML）。覆盖式替换由 Service 事务编排。
 */
public interface EvaluationProjectMapper extends BaseMapper<EvaluationProject> {

    /** 已绑定该项目名的其他 enabled evaluation id（排除 excludeEvaluationId；可空）。 */
    Optional<String> findOtherEnabledIdBoundToProject(@Param("projectName") String projectName,
                                                      @Param("excludeEvaluationId") String excludeEvaluationId);

    /** 该项目名是否存在任何绑定行。 */
    int countBindingForProject(@Param("projectName") String projectName);
}
