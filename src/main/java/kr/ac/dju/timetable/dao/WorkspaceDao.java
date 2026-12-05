package kr.ac.dju.timetable.dao;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeSet;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.service.AppException;

public final class WorkspaceDao {
    public record EventTime(int day, int start, int end) {}
    public record ManualEvent(String id, String name, String classroom, String professor, BigDecimal credits,
                              List<EventTime> times) {}
    public record Table(String id, String name, List<String> items, List<ManualEvent> events) {}
    public record Workspace(List<Table> tables, List<String> completed, String completedVersion, String activeId) {}
    private final Database database;

    public WorkspaceDao(Database database) { this.database = database; }

    public Workspace load(String studentId) throws SQLException {
        return transaction(studentId, connection -> null);
    }

    public Workspace create(String studentId, String name) throws SQLException {
        return transaction(studentId, connection -> insertTable(connection, studentId, name));
    }

    public Workspace rename(String studentId, long tableId, String name, String expectedName) throws SQLException {
        return transaction(studentId, connection -> {
            String current = requireOwner(connection, studentId, tableId);
            if (!current.equals(name) && !current.equals(expectedName)) {
                throw new AppException(409, "시간표 이름이 다른 창에서 변경됐습니다. 최신 내용을 확인하세요.");
            }
            try (var statement = connection.prepareStatement("UPDATE timetable SET name=? WHERE timetable_id=? AND student_id=?")) {
                statement.setString(1, name);
                statement.setLong(2, tableId);
                statement.setString(3, studentId);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace delete(String studentId, long tableId) throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            try (var items = connection.prepareStatement("DELETE FROM timetable_item WHERE timetable_id=?");
                 var table = connection.prepareStatement("DELETE FROM timetable WHERE timetable_id=? AND student_id=?")) {
                items.setLong(1, tableId);
                items.executeUpdate();
                table.setLong(1, tableId);
                table.setString(2, studentId);
                table.executeUpdate();
            }
            return null;
        });
    }

    public Workspace selectCourse(String studentId, long tableId, String code, String section, String expectedSection)
            throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            try (var statement = connection.prepareStatement(
                    "SELECT is_offered FROM course_section WHERE course_code=? AND section_no=? FOR SHARE")) {
                statement.setString(1, code);
                statement.setString(2, section);
                try (var result = statement.executeQuery()) {
                    if (!result.next() || !result.getBoolean(1)) throw new AppException(400, "현재 개설 중인 분반을 선택하세요.");
                }
            }
            String current = selectedSection(connection, tableId, code);
            if (!section.equals(current) && !java.util.Objects.equals(current, expectedSection)) {
                throw new AppException(409, "다른 창에서 선택한 분반이 변경됐습니다. 최신 시간표를 확인하세요.");
            }
            try (var statement = connection.prepareStatement("INSERT INTO timetable_item(timetable_id,course_code,section_no)"
                    + " VALUES(?,?,?) ON DUPLICATE KEY UPDATE section_no=?")) {
                statement.setLong(1, tableId);
                statement.setString(2, code);
                statement.setString(3, section);
                statement.setString(4, section);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace removeCourse(String studentId, long tableId, String code, String expectedSection) throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            String current = selectedSection(connection, tableId, code);
            if (current != null && !current.equals(expectedSection)) {
                throw new AppException(409, "다른 창에서 선택한 분반이 변경됐습니다. 최신 시간표를 확인하세요.");
            }
            try (var statement = connection.prepareStatement("DELETE FROM timetable_item WHERE timetable_id=? AND course_code=?")) {
                statement.setLong(1, tableId);
                statement.setString(2, code);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace addEvent(String studentId, long tableId, ManualEvent event) throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            try (var check = connection.prepareStatement("SELECT 1 FROM timetable_event WHERE timetable_id=? AND event_id=?")) {
                check.setLong(1, tableId);
                check.setString(2, event.id());
                try (var result = check.executeQuery()) {
                    if (result.next()) return Long.toString(tableId); // A retry has already saved this event.
                }
            }
            try (var statement = connection.prepareStatement("INSERT INTO timetable_event"
                    + "(timetable_id,event_id,name,classroom,professor,credits) VALUES(?,?,?,?,?,?)")) {
                statement.setLong(1, tableId);
                statement.setString(2, event.id());
                statement.setString(3, event.name());
                statement.setString(4, event.classroom());
                statement.setString(5, event.professor());
                statement.setBigDecimal(6, event.credits());
                statement.executeUpdate();
            }
            if (event.times().isEmpty()) return Long.toString(tableId);
            try (var statement = connection.prepareStatement("INSERT INTO timetable_event_time"
                    + "(timetable_id,event_id,weekday,start_period,end_period) VALUES(?,?,?,?,?)")) {
                for (EventTime time : event.times()) {
                    statement.setLong(1, tableId);
                    statement.setString(2, event.id());
                    statement.setInt(3, time.day());
                    statement.setInt(4, time.start());
                    statement.setInt(5, time.end());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace removeEvent(String studentId, long tableId, String eventId) throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            try (var statement = connection.prepareStatement("DELETE FROM timetable_event WHERE timetable_id=? AND event_id=?")) {
                statement.setLong(1, tableId);
                statement.setString(2, eventId);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace saveCompleted(String studentId, List<String> requested, String expectedVersion) throws SQLException {
        List<String> codes = new ArrayList<>(new TreeSet<>(requested));
        return transaction(studentId, connection -> {
            List<String> current = completedCourses(connection, studentId);
            if (!current.equals(codes) && !version(current).equals(expectedVersion)) {
                throw new AppException(409, "이수 목록이 다른 창에서 변경됐습니다. 최신 목록을 확인한 뒤 다시 등록하세요.");
            }
            try (var statement = connection.prepareStatement("DELETE FROM completed_course WHERE student_id=?")) {
                statement.setString(1, studentId);
                statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("INSERT INTO completed_course(student_id,course_code) VALUES(?,?)")) {
                for (String code : codes) {
                    statement.setString(1, studentId);
                    statement.setString(2, code);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    private Workspace transaction(String studentId, Update update) throws SQLException {
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.prepareStatement("SELECT student_id FROM student WHERE student_id=? FOR UPDATE")) {
                    statement.setString(1, studentId);
                    try (var result = statement.executeQuery()) {
                        if (!result.next()) throw new AppException(401, "다시 로그인하세요.");
                    }
                }
                String activeId = update.apply(connection);
                List<Table> tables = tables(connection, studentId);
                if (tables.isEmpty()) {
                    activeId = insertTable(connection, studentId, "기본 시간표");
                    tables = tables(connection, studentId);
                }
                List<String> completed = completedCourses(connection, studentId);
                Workspace workspace = new Workspace(tables, completed, version(completed),
                        activeId == null ? tables.get(0).id() : activeId);
                connection.commit();
                return workspace;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private String requireOwner(Connection connection, String studentId, long tableId) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT name FROM timetable WHERE timetable_id=? AND student_id=?")) {
            statement.setLong(1, tableId);
            statement.setString(2, studentId);
            try (var result = statement.executeQuery()) {
                if (!result.next()) throw new AppException(404, "시간표를 찾을 수 없습니다.");
                return result.getString(1);
            }
        }
    }

    private String insertTable(Connection connection, String studentId, String name) throws SQLException {
        try (var statement = connection.prepareStatement("INSERT INTO timetable(student_id,name) VALUES(?,?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, studentId);
            statement.setString(2, name);
            statement.executeUpdate();
            try (var result = statement.getGeneratedKeys()) {
                if (!result.next()) throw new SQLException("Timetable key was not returned");
                return Long.toString(result.getLong(1));
            }
        }
    }

    private String selectedSection(Connection connection, long tableId, String code) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT section_no FROM timetable_item WHERE timetable_id=? AND course_code=?")) {
            statement.setLong(1, tableId);
            statement.setString(2, code);
            try (var result = statement.executeQuery()) { return result.next() ? result.getString(1) : null; }
        }
    }

    private List<Table> tables(Connection connection, String studentId) throws SQLException {
        var tables = new LinkedHashMap<String, Table>();
        try (var statement = connection.prepareStatement("SELECT t.timetable_id,t.name,i.course_code,i.section_no FROM timetable t"
                + " LEFT JOIN timetable_item i ON i.timetable_id=t.timetable_id WHERE t.student_id=? ORDER BY t.timetable_id,i.course_code")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String id = Long.toString(result.getLong("timetable_id"));
                    Table table = tables.get(id);
                    if (table == null) {
                        table = new Table(id, result.getString("name"), new ArrayList<>(), new ArrayList<>());
                        tables.put(id, table);
                    }
                    String code = result.getString("course_code");
                    if (code != null) table.items().add(code + ":" + result.getString("section_no"));
                }
            }
        }
        loadEvents(connection, studentId, tables);
        return new ArrayList<>(tables.values());
    }

    private void loadEvents(Connection connection, String studentId, LinkedHashMap<String, Table> tables) throws SQLException {
        String sql = "SELECT e.timetable_id,e.event_id,e.name,e.classroom,e.professor,e.credits,"
                + " s.weekday,s.start_period,s.end_period FROM timetable t"
                + " JOIN timetable_event e ON e.timetable_id=t.timetable_id"
                + " LEFT JOIN timetable_event_time s ON s.timetable_id=e.timetable_id AND s.event_id=e.event_id"
                + " WHERE t.student_id=? ORDER BY e.timetable_id,e.event_id,s.weekday,s.start_period";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                Table currentTable = null;
                ManualEvent event = null;
                while (result.next()) {
                    Table table = tables.get(Long.toString(result.getLong("timetable_id")));
                    String eventId = result.getString("event_id");
                    if (currentTable != table || event == null || !event.id().equals(eventId)) {
                        event = new ManualEvent(eventId, result.getString("name"), result.getString("classroom"),
                                result.getString("professor"), result.getBigDecimal("credits"), new ArrayList<>());
                        table.events().add(event);
                        currentTable = table;
                    }
                    int weekday = result.getInt("weekday");
                    if (!result.wasNull()) {
                        event.times().add(new EventTime(weekday, result.getInt("start_period"), result.getInt("end_period")));
                    }
                }
            }
        }
    }

    private List<String> completedCourses(Connection connection, String studentId) throws SQLException {
        List<String> codes = new ArrayList<>();
        try (var statement = connection.prepareStatement("SELECT course_code FROM completed_course WHERE student_id=? ORDER BY course_code")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) { while (result.next()) codes.add(result.getString(1)); }
        }
        return codes;
    }

    private String version(List<String> codes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\n", codes).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    @FunctionalInterface
    private interface Update { String apply(Connection connection) throws SQLException; }
}
