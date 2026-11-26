package kr.ac.dju.timetable.dao;

import com.google.gson.Gson;
import jakarta.servlet.ServletContext;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kr.ac.dju.timetable.config.Database;

public final class CatalogDao {
    public record Meeting(int day, List<Integer> periods, String room) {}
    public record Course(String code, String section, String name, String professor, BigDecimal credits,
                         Integer year, String category, boolean offered, List<Meeting> meetings) {}
    public record Catalog(List<Course> courses, int maxPeriod) {}
    private final Database database;

    public CatalogDao(Database database) { this.database = database; }

    public void seedIfEmpty(ServletContext context, Gson gson) throws Exception {
        try (Connection connection = database.open()) {
            try (var lock = connection.prepareStatement("SELECT GET_LOCK(CONCAT(DATABASE(),'.catalog.seed'),10)");
                 var acquired = lock.executeQuery()) {
                acquired.next();
                if (acquired.getInt(1) != 1) throw new SQLException("Could not acquire initial catalog lock");
            }
            try {
            try (var statement = connection.prepareStatement("SELECT COUNT(*) FROM course_section");
                 var result = statement.executeQuery()) {
                result.next();
                if (result.getInt(1) != 0) return;
            }
            Catalog source;
            try (var input = context.getResourceAsStream("/assets/courses.json")) {
                if (input == null) throw new IllegalStateException("Initial course catalog is missing");
                source = gson.fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), Catalog.class);
            }
            connection.setAutoCommit(false);
            try {
                try (var section = connection.prepareStatement("INSERT INTO course_section"
                        + "(course_code,section_no,course_name,professor,credits,target_year,category,is_offered)"
                        + " VALUES(?,?,?,?,?,?,?,?)");
                     var time = connection.prepareStatement("INSERT INTO class_time"
                        + "(course_code,section_no,weekday,period_code,classroom) VALUES(?,?,?,?,?)")) {
                    for (Course course : source.courses()) {
                        section.setString(1, course.code());
                        section.setString(2, course.section());
                        section.setString(3, course.name());
                        section.setString(4, course.professor());
                        section.setBigDecimal(5, course.credits());
                        section.setObject(6, course.year());
                        section.setString(7, course.category());
                        section.setBoolean(8, course.offered());
                        section.addBatch();
                        for (Meeting meeting : course.meetings()) {
                            for (int period : meeting.periods()) {
                                time.setString(1, course.code());
                                time.setString(2, course.section());
                                time.setInt(3, meeting.day());
                                time.setString(4, Integer.toString(period));
                                time.setString(5, meeting.room());
                                time.addBatch();
                            }
                        }
                    }
                    section.executeBatch();
                    time.executeBatch();
                }
                connection.commit();
                context.log("Initial course catalog registered: " + source.courses().size() + " sections");
            } catch (Exception error) {
                connection.rollback();
                throw error;
            }
            } finally {
                try (var release = connection.prepareStatement("SELECT RELEASE_LOCK(CONCAT(DATABASE(),'.catalog.seed'))")) {
                    release.execute();
                }
            }
        }
    }

    public Catalog load() throws SQLException {
        try (var connection = database.open()) { return load(connection); }
    }

    public Catalog load(Connection connection) throws SQLException {
        Map<String, Course> courses = new LinkedHashMap<>();
        int maxPeriod = 9;
        String sql = "SELECT s.*,t.weekday,t.period_code,t.classroom FROM course_section s"
                + " LEFT JOIN class_time t ON t.course_code=s.course_code AND t.section_no=s.section_no"
                + " ORDER BY s.course_code,s.section_no,t.weekday,CAST(t.period_code AS UNSIGNED)";
        try (var statement = connection.prepareStatement(sql);
             var result = statement.executeQuery()) {
            while (result.next()) {
                String key = result.getString("course_code") + ":" + result.getString("section_no");
                Course course = courses.get(key);
                if (course == null) {
                    int year = result.getInt("target_year");
                    Integer targetYear = result.wasNull() ? null : year;
                    course = new Course(result.getString("course_code"), result.getString("section_no"),
                            result.getString("course_name"), empty(result.getString("professor")),
                            result.getBigDecimal("credits"), targetYear, empty(result.getString("category")),
                            result.getBoolean("is_offered"), new ArrayList<>());
                    courses.put(key, course);
                }
                String periodCode = result.getString("period_code");
                if (periodCode == null) continue;
                int period = Integer.parseInt(periodCode);
                maxPeriod = Math.max(maxPeriod, period);
                int day = result.getInt("weekday");
                String room = empty(result.getString("classroom"));
                Meeting meeting = course.meetings().stream()
                        .filter(value -> value.day() == day && value.room().equals(room)).findFirst().orElse(null);
                if (meeting == null) {
                    meeting = new Meeting(day, new ArrayList<>(), room);
                    course.meetings().add(meeting);
                }
                meeting.periods().add(period);
            }
        }
        return new Catalog(new ArrayList<>(courses.values()), maxPeriod);
    }

    private static String empty(String value) { return value == null ? "" : value; }
}
