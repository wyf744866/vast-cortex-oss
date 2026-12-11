package cn.com.vastbase.vastcortex.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

/**
 * 管理员认证 H2 夹具：建 {@code vc_department} / {@code vc_admin_user} 并插入种子行。
 */
public final class AdminAuthH2Support {

    private AdminAuthH2Support() {
    }

    public static DataSource newDataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:admin_auth_" + System.nanoTime()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        return ds;
    }

    public static void createAdminUserTable(DataSource dataSource) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_department (
                    id VARCHAR(64) NOT NULL,
                    name VARCHAR(64) NOT NULL,
                    description TEXT,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (id),
                    CONSTRAINT uq_vc_department_name UNIQUE (name)
                )
                """);
        jdbc.update(
                "INSERT INTO vast_cortex.vc_department (id, name, description) VALUES (?, ?, ?)",
                "default",
                "默认",
                "平台默认部门");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_admin_user (
                    id VARCHAR(64) NOT NULL,
                    username VARCHAR(64) NOT NULL,
                    password_hash TEXT NOT NULL,
                    role VARCHAR(16) NOT NULL,
                    department_id VARCHAR(64) NOT NULL,
                    display_name VARCHAR(128),
                    status VARCHAR(16) NOT NULL,
                    deleted_at TIMESTAMP,
                    last_login_at TIMESTAMP,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (id),
                    CONSTRAINT uq_vc_admin_user_username UNIQUE (username)
                )
                """);
    }

    public static void insertAdmin(DataSource dataSource, String passwordHash) {
        insertUser(dataSource, "admin", "admin", passwordHash, "superadmin");
    }

    public static void insertUser(
            DataSource dataSource,
            String id,
            String username,
            String passwordHash,
            String role) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update(
                """
                INSERT INTO vast_cortex.vc_admin_user
                    (id, username, password_hash, role, department_id, status)
                VALUES (?, ?, ?, ?, 'default', 'active')
                """,
                id,
                username,
                passwordHash,
                role);
    }
}
