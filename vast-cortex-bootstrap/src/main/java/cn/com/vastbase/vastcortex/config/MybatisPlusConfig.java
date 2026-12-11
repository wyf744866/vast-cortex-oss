package cn.com.vastbase.vastcortex.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 装配（persistence 设计 D8）。
 * <p>
 * 业务表 Mapper 统一落在各能力包的 {@code mapper} 子包（如 {@code llm.mapper}、{@code convert.task.mapper}），
 * 此处通配扫描；向量层（VectorStoreFactory 系）与 AgentScope 自管表不走 Mapper，不在此列。
 * 不装配分页拦截器：现有 LIMIT/OFFSET 均为显式 SQL，随 Mapper XML 迁移，无需 MP 改写。
 */
@Configuration
@MapperScan("cn.com.vastbase.vastcortex.**.mapper")
public class MybatisPlusConfig {
}
