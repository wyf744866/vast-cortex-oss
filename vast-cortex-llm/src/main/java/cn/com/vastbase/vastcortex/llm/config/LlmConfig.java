package cn.com.vastbase.vastcortex.llm.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * LLM 模块装配入口：启用 {@link LlmProperties} 与事务。
 * Registry / Handler / Gateway / Bootstrap / Crypto / Repository / ModelAdminServiceImpl 为组件扫描。
 */
@Configuration
@EnableConfigurationProperties(LlmProperties.class)
@EnableTransactionManagement
public class LlmConfig {
}
