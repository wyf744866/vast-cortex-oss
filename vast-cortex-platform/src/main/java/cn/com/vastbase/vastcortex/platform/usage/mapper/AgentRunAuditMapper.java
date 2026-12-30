package cn.com.vastbase.vastcortex.platform.usage.mapper;

import cn.com.vastbase.vastcortex.platform.usage.entity.AgentRunAudit;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * {@code vc_agent_run_audit} 表访问。汇总走 XML。
 */
public interface AgentRunAuditMapper extends BaseMapper<AgentRunAudit> {

    Map<String, Object> summarize(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("userId") String userId);

    List<Map<String, Object>> trendByDay(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("userId") String userId);

    List<Map<String, Object>> rankByAgent(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("userId") String userId,
            @Param("limit") int limit);

    List<Map<String, Object>> rankByUser(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("limit") int limit);

    int deleteExpired(
            @Param("cutoff") Instant cutoff,
            @Param("limit") int limit);
}
