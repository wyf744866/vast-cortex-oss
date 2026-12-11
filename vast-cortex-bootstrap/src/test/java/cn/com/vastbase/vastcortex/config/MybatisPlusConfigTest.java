package cn.com.vastbase.vastcortex.config;

import cn.com.vastbase.vastcortex.canary.deep.nested.entity.CanaryRow;
import cn.com.vastbase.vastcortex.canary.deep.nested.mapper.CanaryMapper;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基建验收（任务 1.2 / 1.4）：
 * <ul>
 *   <li>{@code @MapperScan} 的 {@code **} 通配符能扫到深层 mapper 包（canary.deep.nested.mapper 仅能经通配匹配）；</li>
 *   <li>MP 生成 SQL（含 db-config.schema 前缀）经真实 MyBatis 管线在 H2 上可执行。</li>
 * </ul>
 * 驱动与向量面不受影响的保障：datasource 仍为 org.postgresql（application.yml 未改），
 * spring.autoconfigure.exclude 清单未涉 mybatis，向量存储工厂为自定义配置类不走 MP。
 */
class MybatisPlusConfigTest {

    private static final String H2_URL = "jdbc:h2:mem:mp_canary;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            + ";INIT=CREATE SCHEMA IF NOT EXISTS vast_cortex\\;"
            + "CREATE TABLE IF NOT EXISTS vast_cortex.canary_row (id BIGINT PRIMARY KEY, name VARCHAR(64))";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MybatisPlusAutoConfiguration.class))
            .withUserConfiguration(MybatisPlusConfig.class, H2DataSourceConfig.class)
            .withPropertyValues(
                    "mybatis-plus.global-config.banner=false",
                    "mybatis-plus.global-config.db-config.schema=vast_cortex");

    @Test
    void wildcardMapperScanRegistersDeepMapperAndSqlExecutes() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(CanaryMapper.class);
            CanaryMapper mapper = context.getBean(CanaryMapper.class);
            CanaryRow row = new CanaryRow();
            row.setId(1L);
            row.setName("canary");
            assertThat(mapper.insert(row)).isEqualTo(1);
            CanaryRow loaded = mapper.selectById(1L);
            assertThat(loaded).isNotNull();
            assertThat(loaded.getName()).isEqualTo("canary");
        });
    }

    @Configuration
    static class H2DataSourceConfig {

        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(H2_URL, "sa", "");
        }
    }
}
