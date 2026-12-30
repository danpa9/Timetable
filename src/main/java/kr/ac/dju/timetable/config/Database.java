package kr.ac.dju.timetable.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.ServletContext;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

public final class Database implements AutoCloseable {
    private static final int MAX_CONNECTIONS = 15;
    private static final long WAIT_FOR_CONNECTION_MS = 10_000;

    private final HikariDataSource connections;

    public Database(ServletContext context) throws IOException {
        Properties properties = new Properties();
        try (var input = context.getResourceAsStream("/WEB-INF/db.properties")) {
            if (input != null) properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
        HikariConfig config = new HikariConfig();
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");
        config.setJdbcUrl(setting("TIMETABLE_DB_URL", properties, "db.url", "jdbc:mysql://localhost:3306/jsp_timetable"));
        config.setUsername(setting("TIMETABLE_DB_USER", properties, "db.user", "root"));
        config.setPassword(setting("TIMETABLE_DB_PASSWORD", properties, "db.password", ""));
        config.setMaximumPoolSize(MAX_CONNECTIONS);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(WAIT_FOR_CONNECTION_MS);
        connections = new HikariDataSource(config);
    }

    private String setting(String environment, Properties properties, String key, String fallback) {
        String configured = System.getenv(environment);
        return configured == null ? properties.getProperty(key, fallback) : configured;
    }

    /** Borrows a shared connection. Closing it returns it to the pool with its settings reset. */
    public Connection open() throws SQLException {
        return connections.getConnection();
    }

    @Override
    public void close() { connections.close(); }
}
