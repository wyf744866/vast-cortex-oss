package cn.com.vastbase.vastcortex.config;

import org.flywaydb.core.api.configuration.Configuration;
import org.flywaydb.core.internal.database.base.Database;
import org.flywaydb.core.internal.jdbc.JdbcConnectionFactory;
import org.flywaydb.core.internal.jdbc.StatementInterceptor;
import org.flywaydb.database.postgresql.PostgreSQLConnection;
import org.flywaydb.database.postgresql.PostgreSQLDatabase;
import org.flywaydb.database.postgresql.PostgreSQLDatabaseType;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Vastbase / openGauss 要求 {@code SET ROLE ... PASSWORD}，
 * Flyway 恢复连接时发的无密码 {@code SET ROLE} 会失败；改为 {@code RESET ROLE}。
 */
public class VastbaseFlywayDatabaseType extends PostgreSQLDatabaseType {

    private static final String RESET_ROLE_SQL = "RESET ROLE";
    private static final int PRIORITY_ABOVE_POSTGRESQL = 1;

    @Override
    public int getPriority() {
        return PRIORITY_ABOVE_POSTGRESQL;
    }

    @Override
    public Database<PostgreSQLConnection> createDatabase(Configuration configuration,
                                                         JdbcConnectionFactory jdbcConnectionFactory,
                                                         StatementInterceptor statementInterceptor) {
        return new PostgreSQLDatabase(configuration, jdbcConnectionFactory, statementInterceptor) {
            @Override
            protected PostgreSQLConnection doGetConnection(Connection connection) {
                return new PostgreSQLConnection(this, connection) {
                    @Override
                    protected void doRestoreOriginalState() throws SQLException {
                        jdbcTemplate.execute(RESET_ROLE_SQL);
                    }
                };
            }
        };
    }
}
