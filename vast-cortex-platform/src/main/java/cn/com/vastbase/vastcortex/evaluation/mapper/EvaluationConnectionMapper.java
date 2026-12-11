package cn.com.vastbase.vastcortex.evaluation.mapper;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationConnectionRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/**
 * vc_evaluation 表行访问。领域转换在 {@link EvaluationConnectionRecord}；探活 CAS 与项目 JOIN 查询走 XML。
 */
public interface EvaluationConnectionMapper extends BaseMapper<EvaluationConnectionRecord> {

    /**
     * CAS 写探活列（只动 probe 列，不碰 updated_at）。期望值非空时作为 WHERE 条件。
     *
     * @return 命中行数（0 = 行不存在或条件不匹配）
     */
    int updateProbeCas(@Param("id") String id,
                       @Param("expectedFailures") Integer expectedFailures,
                       @Param("expectedUpdatedAt") Instant expectedUpdatedAt,
                       @Param("d") ProbeWriteDecision decision);

    /** 绑定了指定项目名的 enabled 连接（按名称排序）。 */
    List<EvaluationConnectionRecord> listEnabledForProject(@Param("projectName") String projectName);
}
