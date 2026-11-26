package kr.ac.dju.timetable.dao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.dao.CatalogDao.*;
import kr.ac.dju.timetable.service.AppException;
import kr.ac.dju.timetable.web.Json;

public final class CatalogImportDao {
    public record Summary(int sections, int courses, int offered, int times) {}
    public record Change(Course course, String change) {}
    public record Impact(int items, int timetables, String version) {}
    public record Plan(String version, Summary current, Summary incoming, int added, int changed, int removed,
                       int unchanged, List<Change> rows, Impact updateImpact, Impact newTermImpact) {}
    public record Applied(int sections, int times, int clearedItems, String mode) {}
    private record Selection(String timetableId, String code, String section) {}
    private final Database database;
    private final CatalogDao catalog;
    public CatalogImportDao(Database database, CatalogDao catalog) { this.database = database; this.catalog = catalog; }

    public Plan preview(Catalog incoming) throws SQLException {
        try (var connection = database.open()) {
            connection.setReadOnly(true); connection.setAutoCommit(false);
            try { return plan(catalog.load(connection), incoming, selections(connection, false)); }
            finally { connection.rollback(); }
        }
    }

    public Applied apply(String studentId, Catalog incoming, Plan expected, String mode, boolean confirm) throws SQLException {
        if (!Set.of("UPDATE", "NEW_TERM").contains(mode)) throw new AppException(400, "반영 방식을 선택하세요.");
        try (var connection = database.open()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.prepareStatement("SELECT role FROM student WHERE student_id=?")) {
                    statement.setString(1, studentId);
                    try (var result = statement.executeQuery()) {
                        if (!result.next() || !"ADMIN".equals(result.getString(1))) throw new AppException(403, "관리자만 이용할 수 있습니다.");
                    }
                }
                // 수강 선택은 같은 개설 분반에 FOR SHARE를 사용하므로 갱신 중 끼어들지 않습니다.
                try (var statement = connection.prepareStatement("SELECT course_code,section_no FROM course_section ORDER BY course_code,section_no FOR UPDATE");
                     var result = statement.executeQuery()) { while (result.next()) { /* acquire row locks */ } }
                Catalog current = catalog.load(connection);
                List<Selection> selected = selections(connection, true);
                Plan actual = plan(current, incoming, selected);
                if (!actual.version().equals(expected.version())) throw new AppException(409, "개설강좌가 다른 작업에서 변경됐습니다. 파일을 다시 선택해 미리보기를 갱신하세요.");
                Impact impact = mode.equals("NEW_TERM") ? actual.newTermImpact() : actual.updateImpact();
                Impact previous = mode.equals("NEW_TERM") ? expected.newTermImpact() : expected.updateImpact();
                if (!impact.version().equals(previous.version())) throw new AppException(409, "영향받는 시간표가 미리보기 이후 변경됐습니다. 파일을 다시 선택해 확인하세요.");
                if ((mode.equals("NEW_TERM") || impact.items() > 0) && !confirm) throw new AppException(400, "시간표 강좌 초기화 안내를 확인하고 동의란을 선택하세요.");
                Map<String, Course> next = index(incoming);
                try (var statement = connection.prepareStatement("DELETE FROM timetable_item WHERE timetable_id=? AND course_code=?")) {
                    for (Selection item : selected) {
                        Course replacement = next.get(item.code() + ":" + item.section());
                        if (mode.equals("NEW_TERM") || replacement == null || !replacement.offered()) {
                            statement.setLong(1, Long.parseLong(item.timetableId())); statement.setString(2, item.code()); statement.addBatch();
                        }
                    }
                    statement.executeBatch();
                }
                try (var statement = connection.prepareStatement("DELETE FROM class_time")) { statement.executeUpdate(); }
                try (var statement = connection.prepareStatement("DELETE FROM course_section WHERE course_code=? AND section_no=?")) {
                    for (Course old : current.courses()) if (!next.containsKey(key(old))) {
                        statement.setString(1, old.code()); statement.setString(2, old.section()); statement.addBatch();
                    }
                    statement.executeBatch();
                }
                try (var section = connection.prepareStatement("INSERT INTO course_section(course_code,section_no,course_name,professor,credits,target_year,category,is_offered)"
                        + " VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE course_name=?,professor=?,credits=?,target_year=?,category=?,is_offered=?");
                     var time = connection.prepareStatement("INSERT INTO class_time(course_code,section_no,weekday,period_code,classroom) VALUES(?,?,?,?,?)")) {
                    for (Course course : incoming.courses()) {
                        section.setString(1, course.code()); section.setString(2, course.section());
                        section.setString(3, course.name()); section.setString(4, course.professor()); section.setBigDecimal(5, course.credits());
                        section.setObject(6, course.year()); section.setString(7, course.category()); section.setBoolean(8, course.offered());
                        section.setString(9, course.name()); section.setString(10, course.professor()); section.setBigDecimal(11, course.credits());
                        section.setObject(12, course.year()); section.setString(13, course.category()); section.setBoolean(14, course.offered()); section.addBatch();
                        for (Meeting meeting : course.meetings()) for (int period : meeting.periods()) {
                            time.setString(1, course.code()); time.setString(2, course.section()); time.setInt(3, meeting.day());
                            time.setString(4, Integer.toString(period)); time.setString(5, meeting.room()); time.addBatch();
                        }
                    }
                    section.executeBatch(); time.executeBatch();
                }
                connection.commit();
                return new Applied(incoming.courses().size(), summary(incoming).times(), impact.items(), mode);
            } catch (SQLException | RuntimeException error) { connection.rollback(); throw error; }
        }
    }

    private Plan plan(Catalog current, Catalog incoming, List<Selection> selected) {
        Map<String, Course> old = index(current), next = index(incoming);
        List<Change> changes = new ArrayList<>(); int added = 0, changed = 0, removed = 0, unchanged = 0;
        for (Course course : incoming.courses()) {
            Course previous = old.get(key(course)); String type;
            if (previous == null) { type = "added"; added++; }
            else if (!canonical(previous).equals(canonical(course))) { type = "changed"; changed++; }
            else { type = "unchanged"; unchanged++; }
            changes.add(new Change(course, type));
        }
        for (Course course : current.courses()) if (!next.containsKey(key(course))) { changes.add(new Change(course, "removed")); removed++; }
        List<Selection> affected = selected.stream().filter(item -> {
            Course replacement = next.get(item.code() + ":" + item.section());
            return replacement == null || !replacement.offered();
        }).toList();
        List<String> fingerprints = current.courses().stream().sorted(Comparator.comparing(CatalogImportDao::key)).map(this::canonical).toList();
        return new Plan(hash(String.join("\n", fingerprints)), summary(current), summary(incoming), added, changed, removed, unchanged,
                changes, impact(affected), impact(selected));
    }
    private String canonical(Course course) {
        List<Meeting> meetings = course.meetings().stream().map(m -> new Meeting(m.day(), m.periods().stream().sorted().toList(), m.room()))
                .sorted(Comparator.comparingInt(Meeting::day).thenComparing(Meeting::room)).toList();
        return Json.GSON.toJson(new Course(course.code(), course.section(), course.name(), course.professor(),
                course.credits() == null ? null : course.credits().stripTrailingZeros(), course.year(), course.category(), course.offered(), meetings));
    }
    private Impact impact(List<Selection> items) {
        return new Impact(items.size(), (int) items.stream().map(Selection::timetableId).distinct().count(), hash(Json.GSON.toJson(items)));
    }
    private Summary summary(Catalog data) {
        return new Summary(data.courses().size(), (int) data.courses().stream().map(Course::code).distinct().count(),
                (int) data.courses().stream().filter(Course::offered).count(),
                data.courses().stream().flatMap(course -> course.meetings().stream()).mapToInt(m -> m.periods().size()).sum());
    }
    private Map<String, Course> index(Catalog catalog) {
        Map<String, Course> map = new LinkedHashMap<>(); for (Course course : catalog.courses()) map.put(key(course), course); return map;
    }
    private List<Selection> selections(Connection connection, boolean lock) throws SQLException {
        List<Selection> items = new ArrayList<>();
        try (var statement = connection.prepareStatement("SELECT timetable_id,course_code,section_no FROM timetable_item ORDER BY timetable_id,course_code" + (lock ? " FOR UPDATE" : ""));
             var result = statement.executeQuery()) {
            while (result.next()) items.add(new Selection(Long.toString(result.getLong(1)), result.getString(2), result.getString(3)));
        }
        return items;
    }
    private static String key(Course course) { return course.code() + ":" + course.section(); }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}
