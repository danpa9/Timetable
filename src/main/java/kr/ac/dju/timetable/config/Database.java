package kr.ac.dju.timetable.config;

import jakarta.servlet.ServletContext;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public final class Database {
    private final String url;
    private final String user;
    private final String password;

    public Database(ServletContext context) throws IOException, ClassNotFoundException {
        Properties properties = new Properties();
        try (var input = context.getResourceAsStream("/WEB-INF/db.properties")) {
            if (input != null) properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
        url = setting("TIMETABLE_DB_URL", properties, "db.url", "jdbc:mysql://localhost:3306/jsp_timetable");
        user = setting("TIMETABLE_DB_USER", properties, "db.user", "root");
        password = setting("TIMETABLE_DB_PASSWORD", properties, "db.password", "");
        Class.forName("com.mysql.cj.jdbc.Driver");
    }

    private String setting(String environment, Properties properties, String key, String fallback) {
        String configured = System.getenv(environment);
        return configured == null ? properties.getProperty(key, fallback) : configured;
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
