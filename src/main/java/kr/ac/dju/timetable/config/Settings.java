package kr.ac.dju.timetable.config;

import jakarta.servlet.ServletContext;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Values kept outside the source: environment variables first, then /WEB-INF/db.properties. */
public final class Settings {
    private final Properties properties = new Properties();

    public Settings(ServletContext context) throws IOException {
        try (var input = context.getResourceAsStream("/WEB-INF/db.properties")) {
            if (input != null) properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
    }

    public String get(String environment, String key, String fallback) {
        String configured = System.getenv(environment);
        return configured == null ? properties.getProperty(key, fallback) : configured;
    }
}
