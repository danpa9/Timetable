package kr.ac.dju.timetable.dao;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.service.AppException;
import kr.ac.dju.timetable.service.Mentoring;

public final class WorkspaceDao {
    public record EventTime(int day, int start, int end) {}
    public record ManualEvent(String id, String name, String classroom, String professor, BigDecimal credits,
                              List<EventTime> times) {}
    public record Table(String id, String name, boolean allowOverlap, String memo, List<String> items, List<ManualEvent> events,
                        Map<String, Integer> colorIndices) {}
    public record Workspace(List<Table> tables, List<String> completed, String completedVersion, String activeId,
                            Integer mentoringCount, int mentoringRequired) {}
    private record TableSettings(String name, boolean allowOverlap, String memo) {}
    private record Period(int day, int number) {}
    private record ColorlessItem(long tableId, String key, boolean event) {}
    private static final int PALETTE_SIZE = 10;
    private static final List<String> WEEKDAYS = List.of("월", "화", "수", "목", "금", "토", "일");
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
            String current = requireOwner(connection, studentId, tableId).name();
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

    public Workspace setOverlapPermission(String studentId, long tableId, boolean allowOverlap) throws SQLException {
        return transaction(studentId, connection -> {
            requireOwner(connection, studentId, tableId);
            try (var statement = connection.prepareStatement("UPDATE timetable SET allow_overlap=? WHERE timetable_id=?")) {
                statement.setBoolean(1, allowOverlap);
                statement.setLong(2, tableId);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace saveMemo(String studentId, long tableId, String memo, String expectedMemo) throws SQLException {
        return transaction(studentId, connection -> {
            String current = requireOwner(connection, studentId, tableId).memo();
            if (!current.equals(memo) && !current.equals(expectedMemo)) {
                throw new AppException(409, "메모가 다른 창에서 변경됐습니다. 창을 닫으면 최신 메모를 볼 수 있고, 다시 저장하면 지금 내용으로 바뀝니다.");
            }
            try (var statement = connection.prepareStatement("UPDATE timetable SET memo=? WHERE timetable_id=?")) {
                statement.setString(1, memo);
                statement.setLong(2, tableId);
                statement.executeUpdate();
            }
            return Long.toString(tableId);
        });
    }

    public Workspace selectCourse(String studentId, long tableId, String code, String section, String expectedSection)
            throws SQLException {
        return transaction(studentId, connection -> {
            TableSettings settings = requireOwner(connection, studentId, tableId);
            try (var statement = connection.prepareStatement(
                    "SELECT is_offered FROM course_section WHERE course_code=? AND section_no=? FOR SHARE")) {
                statement.setString(1, code);
                statement.setString(2, section);
                try (var result = statement.executeQuery()) {
                    if (!result.next() || !result.getBoolean(1)) throw new AppException(400, "현재 개설 중인 분반을 선택하세요.");
                }
            }
            String current = selectedSection(connection, tableId, code);
            if (section.equals(current)) return Long.toString(tableId);
            if (!Objects.equals(current, expectedSection)) {
                throw new AppException(409, "다른 창에서 선택한 분반이 변경됐습니다. 최신 시간표를 확인하세요.");
            }
            if (!settings.allowOverlap()) {
                Set<Period> addedPeriods = sectionPeriods(connection, code, section);
                // A period shared by both sections can only retain an existing overlap.
                if (current != null) addedPeriods.removeAll(sectionPeriods(connection, code, current));
                rejectNewOverlap(connection, tableId, code, addedPeriods);
            }
            Integer colorIndex = current == null ? nextColorIndex(connection, tableId) : null;
            try (var statement = connection.prepareStatement("INSERT INTO timetable_item(timetable_id,course_code,section_no,color_index)"
                    + " VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE section_no=?")) {
                statement.setLong(1, tableId);
                statement.setString(2, code);
                statement.setString(3, section);
                statement.setObject(4, colorIndex, Types.TINYINT);
                statement.setString(5, section);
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
            TableSettings settings = requireOwner(connection, studentId, tableId);
            try (var check = connection.prepareStatement("SELECT 1 FROM timetable_event WHERE timetable_id=? AND event_id=?")) {
                check.setLong(1, tableId);
                check.setString(2, event.id());
                try (var result = check.executeQuery()) {
                    if (result.next()) return Long.toString(tableId); // A retry has already saved this event.
                }
            }
            if (!settings.allowOverlap()) {
                Set<Period> addedPeriods = new LinkedHashSet<>();
                for (EventTime time : event.times()) {
                    for (int period = time.start(); period <= time.end(); period++) {
                        addedPeriods.add(new Period(time.day(), period));
                    }
                }
                rejectNewOverlap(connection, tableId, null, addedPeriods);
            }
            int colorIndex = nextColorIndex(connection, tableId);
            try (var statement = connection.prepareStatement("INSERT INTO timetable_event"
                    + "(timetable_id,event_id,name,classroom,professor,credits,color_index) VALUES(?,?,?,?,?,?,?)")) {
                statement.setLong(1, tableId);
                statement.setString(2, event.id());
                statement.setString(3, event.name());
                statement.setString(4, event.classroom());
                statement.setString(5, event.professor());
                statement.setBigDecimal(6, event.credits());
                statement.setInt(7, colorIndex);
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

    public Workspace saveCompleted(String studentId, List<String> requested, Integer mentoringCount,
                                   String expectedVersion) throws SQLException {
        List<String> codes = new ArrayList<>(new TreeSet<>(requested));
        codes.removeIf(Mentoring::matches);
        return transaction(studentId, connection -> {
            List<String> current = completedCourses(connection, studentId);
            Integer currentCount = loadMentoringCount(connection, studentId);
            if (current.equals(codes) && Objects.equals(currentCount, mentoringCount)) return null;
            if (!version(current, currentCount).equals(expectedVersion)) {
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
            try (var statement = connection.prepareStatement("UPDATE student SET mentoring_count=? WHERE student_id=?")) {
                statement.setObject(1, mentoringCount, Types.INTEGER);
                statement.setString(2, studentId);
                statement.executeUpdate();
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
                assignMissingColors(connection, studentId);
                String activeId = update.apply(connection);
                List<Table> tables = tables(connection, studentId);
                if (tables.isEmpty()) {
                    activeId = insertTable(connection, studentId, "기본 시간표");
                    tables = tables(connection, studentId);
                }
                List<String> completed = completedCourses(connection, studentId);
                Integer mentoringCount = loadMentoringCount(connection, studentId);
                String completedVersion = version(completed, mentoringCount);
                // Older uploads may include this code even when only one enrollment was completed.
                completed.removeIf(Mentoring::matches);
                if (mentoringCount != null && mentoringCount >= Mentoring.REQUIRED_COUNT) {
                    completed.add(Mentoring.COURSE_CODE);
                }
                Workspace workspace = new Workspace(tables, completed, completedVersion,
                        activeId == null ? tables.get(0).id() : activeId, mentoringCount, Mentoring.REQUIRED_COUNT);
                connection.commit();
                return workspace;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    private TableSettings requireOwner(Connection connection, String studentId, long tableId) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT name,allow_overlap,memo FROM timetable WHERE timetable_id=? AND student_id=? FOR SHARE")) {
            statement.setLong(1, tableId);
            statement.setString(2, studentId);
            try (var result = statement.executeQuery()) {
                if (!result.next()) throw new AppException(404, "시간표를 찾을 수 없습니다.");
                return new TableSettings(result.getString("name"), result.getBoolean("allow_overlap"), result.getString("memo"));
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

    private int nextColorIndex(Connection connection, long tableId) throws SQLException {
        int[] counts = new int[PALETTE_SIZE];
        String sql = """
                SELECT color_index FROM timetable_item WHERE timetable_id=? AND color_index IS NOT NULL
                UNION ALL
                SELECT color_index FROM timetable_event WHERE timetable_id=? AND color_index IS NOT NULL
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, tableId);
            statement.setLong(2, tableId);
            try (var result = statement.executeQuery()) {
                while (result.next()) counts[result.getInt(1) - 1]++;
            }
        }
        int best = 0;
        for (int i = 1; i < counts.length; i++) {
            if (counts[i] < counts[best]) best = i;
        }
        return best + 1;
    }

    private void assignMissingColors(Connection connection, String studentId) throws SQLException {
        // Existing rows have no historical selection order. Initialize course codes first,
        // then manual events in stable order. The student row is locked by transaction().
        String sql = """
                SELECT i.timetable_id, i.course_code AS entry_id, FALSE AS is_event
                FROM timetable_item i JOIN timetable t ON t.timetable_id=i.timetable_id
                WHERE t.student_id=? AND i.color_index IS NULL
                UNION ALL
                SELECT e.timetable_id, e.event_id, TRUE
                FROM timetable_event e JOIN timetable t ON t.timetable_id=e.timetable_id
                WHERE t.student_id=? AND e.color_index IS NULL
                ORDER BY timetable_id, is_event, entry_id
                """;
        List<ColorlessItem> missing = new ArrayList<>();
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, studentId);
            statement.setString(2, studentId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    missing.add(new ColorlessItem(result.getLong(1), result.getString(2), result.getBoolean(3)));
                }
            }
        }
        for (ColorlessItem item : missing) {
            int colorIndex = nextColorIndex(connection, item.tableId());
            String update = item.event()
                    ? "UPDATE timetable_event SET color_index=? WHERE timetable_id=? AND event_id=? AND color_index IS NULL"
                    : "UPDATE timetable_item SET color_index=? WHERE timetable_id=? AND course_code=? AND color_index IS NULL";
            try (var statement = connection.prepareStatement(update)) {
                statement.setInt(1, colorIndex);
                statement.setLong(2, item.tableId());
                statement.setString(3, item.key());
                statement.executeUpdate();
            }
        }
    }

    private Set<Period> sectionPeriods(Connection connection, String code, String section) throws SQLException {
        Set<Period> periods = new LinkedHashSet<>();
        try (var statement = connection.prepareStatement(
                "SELECT weekday,period_code FROM class_time WHERE course_code=? AND section_no=?"
                + " ORDER BY weekday,CAST(period_code AS UNSIGNED)")) {
            statement.setString(1, code);
            statement.setString(2, section);
            try (var result = statement.executeQuery()) {
                while (result.next()) periods.add(new Period(result.getInt("weekday"), result.getInt("period_code")));
            }
        }
        return periods;
    }

    private void rejectNewOverlap(Connection connection, long tableId, String replacedCourse, Set<Period> addedPeriods)
            throws SQLException {
        if (addedPeriods.isEmpty()) return;
        var occupied = new HashMap<Period, String>();
        String courses = """
                SELECT s.course_name,c.weekday,c.period_code
                FROM timetable_item i
                JOIN course_section s ON s.course_code=i.course_code AND s.section_no=i.section_no
                JOIN class_time c ON c.course_code=i.course_code AND c.section_no=i.section_no
                WHERE i.timetable_id=? AND (? IS NULL OR i.course_code<>?)
                ORDER BY i.course_code
                """;
        try (var statement = connection.prepareStatement(courses)) {
            statement.setLong(1, tableId);
            statement.setString(2, replacedCourse);
            statement.setString(3, replacedCourse);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    var period = new Period(result.getInt("weekday"), result.getInt("period_code"));
                    occupied.putIfAbsent(period, result.getString("course_name"));
                }
            }
        }
        String events = """
                SELECT e.name,t.weekday,t.start_period,t.end_period
                FROM timetable_event e
                JOIN timetable_event_time t ON t.timetable_id=e.timetable_id AND t.event_id=e.event_id
                WHERE e.timetable_id=? ORDER BY e.event_id
                """;
        try (var statement = connection.prepareStatement(events)) {
            statement.setLong(1, tableId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    int day = result.getInt("weekday");
                    int end = result.getInt("end_period");
                    for (int period = result.getInt("start_period"); period <= end; period++) {
                        occupied.putIfAbsent(new Period(day, period), result.getString("name"));
                    }
                }
            }
        }
        for (Period period : addedPeriods) {
            String name = occupied.get(period);
            if (name != null) {
                throw new AppException(409, WEEKDAYS.get(period.day() - 1) + "요일 " + period.number()
                        + "교시 · ‘" + name + "’과 시간이 겹칩니다.");
            }
        }
    }

    private List<Table> tables(Connection connection, String studentId) throws SQLException {
        var tables = new LinkedHashMap<String, Table>();
        try (var statement = connection.prepareStatement("SELECT t.timetable_id,t.name,t.allow_overlap,t.memo,i.course_code,i.section_no,i.color_index FROM timetable t"
                + " LEFT JOIN timetable_item i ON i.timetable_id=t.timetable_id WHERE t.student_id=? ORDER BY t.timetable_id,i.course_code")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String id = Long.toString(result.getLong("timetable_id"));
                    Table table = tables.get(id);
                    if (table == null) {
                        table = new Table(id, result.getString("name"), result.getBoolean("allow_overlap"),
                                result.getString("memo"), new ArrayList<>(), new ArrayList<>(), new LinkedHashMap<>());
                        tables.put(id, table);
                    }
                    String code = result.getString("course_code");
                    if (code != null) {
                        table.items().add(code + ":" + result.getString("section_no"));
                        table.colorIndices().put(code, result.getInt("color_index"));
                    }
                }
            }
        }
        loadEvents(connection, studentId, tables);
        return new ArrayList<>(tables.values());
    }

    private void loadEvents(Connection connection, String studentId, LinkedHashMap<String, Table> tables) throws SQLException {
        String sql = "SELECT e.timetable_id,e.event_id,e.name,e.classroom,e.professor,e.credits,e.color_index,"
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
                        table.colorIndices().put("event:" + eventId, result.getInt("color_index"));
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

    private Integer loadMentoringCount(Connection connection, String studentId) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT mentoring_count FROM student WHERE student_id=?")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getObject("mentoring_count", Integer.class);
            }
        }
    }

    private String version(List<String> codes, Integer mentoringCount) {
        try {
            String data = Objects.toString(mentoringCount, "") + "\n" + String.join("\n", codes);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    @FunctionalInterface
    private interface Update { String apply(Connection connection) throws SQLException; }
}
