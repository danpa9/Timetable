package kr.ac.dju.timetable.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;

public final class Database implements AutoCloseable {
    private static final int MAX_CONNECTIONS = 15;
    private static final long WAIT_FOR_CONNECTION_MS = 10_000;

    private final HikariDataSource connections;

    public Database(Settings settings) {
        HikariConfig config = new HikariConfig();
        config.setDriverClassName("com.mysql.cj.jdbc.Driver");
        config.setJdbcUrl(settings.get("TIMETABLE_DB_URL", "db.url", "jdbc:mysql://localhost:3306/jsp_timetable"));
        config.setUsername(settings.get("TIMETABLE_DB_USER", "db.user", "root"));
        config.setPassword(settings.get("TIMETABLE_DB_PASSWORD", "db.password", ""));
        config.setMaximumPoolSize(MAX_CONNECTIONS);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(WAIT_FOR_CONNECTION_MS);
        connections = new HikariDataSource(config);
    }

    /** Borrows a shared connection. Closing it returns it to the pool with its settings reset. */
    public Connection open() throws SQLException {
        return connections.getConnection();
    }

    @Override
    public void close() { connections.close(); }
}
