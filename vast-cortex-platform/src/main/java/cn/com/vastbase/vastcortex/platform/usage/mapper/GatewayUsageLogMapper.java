package cn.com.vastbase.vastcortex.platform.usage.mapper;

import cn.com.vastbase.vastcortex.platform.usage.entity.GatewayUsageLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * {@code vc_gateway_usage_log} 表访问。汇总走 XML。
 */
public interface GatewayUsageLogMapper extends BaseMapper<GatewayUsageLog> {

    Map<String, Object> summarize(
            @Param("from") Instant from,
            @Param("to") Instant to);

    List<Map<String, Object>> trendByDay(
            @Param("from") Instant from,
            @Param("to") Instant to);

    List<Map<String, Object>> rankByKey(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("limit") int limit);

    List<Map<String, Object>> rankByAlias(
            @Param("from") Instant from,
            @Param("to") Instant to,
            @Param("limit") int limit);

    int deleteExpired(
            @Param("cutoff") Instant cutoff,
            @Param("limit") int limit);
}
