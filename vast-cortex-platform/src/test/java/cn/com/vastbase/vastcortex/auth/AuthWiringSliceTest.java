package cn.com.vastbase.vastcortex.auth;

import cn.com.vastbase.vastcortex.auth.config.AuthProperties;
import cn.com.vastbase.vastcortex.auth.mapper.AuthSecretMapper;
import cn.com.vastbase.vastcortex.auth.service.AuthService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import cn.com.vastbase.vastcortex.auth.service.impl.AuthServiceImpl;
import cn.com.vastbase.vastcortex.auth.service.impl.JwtServiceImpl;
import cn.com.vastbase.vastcortex.auth.support.JwtSigningKeyHolder;
import cn.com.vastbase.vastcortex.auth.support.VcAuthSecretResolver;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

/**
 * 认证切片装配：多构造器的 {@link JwtServiceImpl} 必须在注入构造器上标 {@code @Autowired}，
 * 否则 Spring 会退回无参实例化并启动失败；Mapper 经 mybatis-spring 装配进 Service。
 */
@SpringBootTest(classes = AuthWiringSliceTest.TestApp.class)
class AuthWiringSliceTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @Test
    void wiresAuthBeans() {
        assertNotNull(authService);
        assertNotNull(jwtService);
        assertInstanceOf(AuthServiceImpl.class, authService);
        assertInstanceOf(JwtServiceImpl.class, jwtService);
    }

    @SpringBootConfiguration
    @ComponentScan(basePackages = {
            "cn.com.vastbase.vastcortex.auth.service.impl"
    })
    @MapperScan("cn.com.vastbase.vastcortex.auth.mapper")
    static class TestApp {

        @Bean
        DataSource dataSource() {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("org.h2.Driver");
            ds.setUrl("jdbc:h2:mem:auth_wiring_" + System.nanoTime()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
            ds.setUsername("sa");
            ds.setPassword("");
            return ds;
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
            factoryBean.setDataSource(dataSource);
            GlobalConfig globalConfig = GlobalConfigUtils.defaults();
            globalConfig.getDbConfig().setSchema("vast_cortex");
            factoryBean.setGlobalConfig(globalConfig);
            return factoryBean.getObject();
        }

        @Bean
        JwtSigningKeyHolder jwtSigningKeyHolder() {
            AuthProperties properties = new AuthProperties();
            properties.setJwtSecret("vast-cortex-test-jwt-secret-key-32b");
            AuthSecretMapper unused = mock(AuthSecretMapper.class);
            return new JwtSigningKeyHolder(properties, new VcAuthSecretResolver(unused));
        }
    }
}
