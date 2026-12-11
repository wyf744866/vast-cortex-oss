package cn.com.vastbase.vastcortex.llm.mapper;

import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 首个 Mapper XML 的真实执行验证（mapper/llm/SystemModelMapper.xml）：
 * 确认 namespace、参数绑定与 fallbacks TypeHandler 经 XML 语句在 H2（JSONB→TEXT 惯例列）上成立。
 */
class SystemModelMapperXmlTest {

    private SystemModelMapper mapper;

    @BeforeEach
    void setUp() throws Exception {
        DataSource ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:sysmodel_xml_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        try (var c = ds.getConnection(); var st = c.createStatement()) {
            st.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
            st.execute("""
                    CREATE TABLE vast_cortex.vc_system_model (
                        alias VARCHAR(32) PRIMARY KEY,
                        kind VARCHAR(16) NOT NULL,
                        requires_vision BOOLEAN NOT NULL DEFAULT FALSE,
                        description VARCHAR(128),
                        model_id VARCHAR(64),
                        fallbacks TEXT NOT NULL,
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            st.execute("INSERT INTO vast_cortex.vc_system_model (alias, kind, fallbacks) "
                    + "VALUES ('fast', 'chat', '[\"m1\",\"m2\"]')");
        }
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(ds);
        GlobalConfig globalConfig = GlobalConfigUtils.defaults();
        globalConfig.getDbConfig().setSchema("vast_cortex");
        factoryBean.setGlobalConfig(globalConfig);
        factoryBean.setMapperLocations(new PathMatchingResourcePatternResolver()
                .getResources("classpath*:/mapper/**/*.xml"));
        SqlSessionFactory factory = factoryBean.getObject();
        // mapper 代理绑定本 session，须保持打开（测试类生命周期内使用）
        mapper = factory.openSession(true).getMapper(SystemModelMapper.class);
    }

    @Test
    void clearModelKeepsAliasAndEmptiesFallbacks() {
        assertEquals(1, mapper.clearModel("fast", List.of()));

        SystemModel row = mapper.selectById("fast");
        assertEquals("fast", row.getAlias());
        assertEquals(SystemModelKind.CHAT, row.getKind());
        assertTrue(row.getModelId() == null);
        assertEquals(List.of(), row.getFallbacks());
    }

    @Test
    void replaceFallbacksRoundTrips() {
        assertEquals(1, mapper.replaceFallbacks("fast", List.of("m9", "m8")));

        SystemModel row = mapper.selectById("fast");
        assertEquals(List.of("m9", "m8"), row.getFallbacks());
    }
}
