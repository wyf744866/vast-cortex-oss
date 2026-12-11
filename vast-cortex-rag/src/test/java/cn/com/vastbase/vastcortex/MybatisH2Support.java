package cn.com.vastbase.vastcortex;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import javax.sql.DataSource;

/**
 * H2（MODE=PostgreSQL）单测下构建 MyBatis-Plus 工厂并取 Mapper。
 * <p>
 * <strong>本类为模块本地副本</strong>（同源副本分布于 llm / rag / mcp / platform / agent / dts-agent
 * 六个模块的 src/test，包名一致；2026-09-23 定案：单类规模弃 test-jar 集中、接受副本，
 * <strong>改动任一副本须全量同步其余</strong>——检索同类名即可定位全部）。
 * <p>
 * 要点：
 * <ul>
 *   <li>Mapper 经 {@link SqlSessionTemplate} 获取——Spring 异常翻译（insert-catch 幂等依赖
 *       {@code DuplicateKeyException}）+ 参与 Spring 事务（回滚测试依赖）；裸 openSession 两者皆无。</li>
 *   <li>Environment 用 {@link SpringManagedTransactionFactory}（SqlSessionTemplate 事务同步的硬性要求）。</li>
 *   <li>始终尝试加载 mapper XML（模式为 classpath* 下 mapper 目录全部 xml，无匹配时为空数组）：
 *       带 XML 的模块（llm / dts 等）自动生效，无 XML 模块零影响。
 *       注意 javadoc 中勿用字面量写该模式——内部含注解终止序列，会截断注释。</li>
 *   <li>schema 与生产一致为 vast_cortex（作用于 MP 生成 SQL 的表名前缀）。</li>
 *   <li>需要显式接口注册（模块无 XML）时传 mapperTypes；有 XML 的模块留空由 XML 注册。</li>
 * </ul>
 */
public final class MybatisH2Support {

    private MybatisH2Support() {
    }

    public static SqlSessionFactory sqlSessionFactory(DataSource dataSource, Class<?>... mapperTypes) {
        MybatisConfiguration configuration = new MybatisConfiguration();
        GlobalConfig globalConfig = GlobalConfigUtils.defaults();
        globalConfig.getDbConfig().setSchema("vast_cortex");
        GlobalConfigUtils.setGlobalConfig(configuration, globalConfig);
        configuration.setEnvironment(new Environment("h2-test", new SpringManagedTransactionFactory(), dataSource));
        for (Class<?> mapperType : mapperTypes) {
            configuration.addMapper(mapperType);
        }
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setConfiguration(configuration);
        factoryBean.setDataSource(dataSource);
        try {
            factoryBean.setMapperLocations(new PathMatchingResourcePatternResolver()
                    .getResources("classpath*:/mapper/**/*.xml"));
            return factoryBean.getObject();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build MyBatis-Plus factory for tests", e);
        }
    }

    public static SqlSessionTemplate sqlSessionTemplate(DataSource dataSource, Class<?>... mapperTypes) {
        return new SqlSessionTemplate(sqlSessionFactory(dataSource, mapperTypes));
    }

    public static <M> M mapper(DataSource dataSource, Class<M> mapperType) {
        return sqlSessionTemplate(dataSource, mapperType).getMapper(mapperType);
    }
}
