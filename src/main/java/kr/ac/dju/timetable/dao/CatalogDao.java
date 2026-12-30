package kr.ac.dju.timetable.dao;

import com.google.gson.Gson;
import jakarta.servlet.ServletContext;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.model.CourseSource;
import kr.ac.dju.timetable.model.Department;

public final class CatalogDao {
    public record Meeting(int day, List<Integer> periods, String room) {}
    public record Course(String code, String section, String name, String professor, BigDecimal credits,
                         Integer year, String category, boolean offered, List<Meeting> meetings,
                         CourseSource source) {}
    public record Catalog(List<Course> courses, int maxPeriod) {}
    public record CatalogWithDepartments(Catalog catalog, List<Department> departments) {}

    private static final String UPSERT_SECTION = """
            INSERT INTO course_section (
                course_code, section_no, course_name, professor, credits, target_year, category, is_offered,
                source_credits, source_offered, source_canceled, source_timetable, source_target_year,
                offering_college, offering_department, offering_major, grade_evaluation, lecture_type,
                team_teaching_flag, core_competency, delivery_type, pass_flag, teaching_flag, audience_type,
                area, subarea, detail_area, remarks, syllabus_flag,
                theory_hours, practice_hours, professor_affiliation, course_type,
                module_flag, lecture_evaluation_flag, course_preview, enrollment_limit
            ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,
                      ?,?,?,?,?,?,?,?) AS incoming
            ON DUPLICATE KEY UPDATE
                course_name = incoming.course_name,
                professor = incoming.professor,
                credits = incoming.credits,
                target_year = incoming.target_year,
                category = incoming.category,
                is_offered = incoming.is_offered,
                source_credits = incoming.source_credits,
                source_offered = incoming.source_offered,
                source_canceled = incoming.source_canceled,
                source_timetable = incoming.source_timetable,
                source_target_year = incoming.source_target_year,
                offering_college = incoming.offering_college,
                offering_department = incoming.offering_department,
                offering_major = incoming.offering_major,
                grade_evaluation = incoming.grade_evaluation,
                lecture_type = incoming.lecture_type,
                team_teaching_flag = incoming.team_teaching_flag,
                core_competency = incoming.core_competency,
                delivery_type = incoming.delivery_type,
                pass_flag = incoming.pass_flag,
                teaching_flag = incoming.teaching_flag,
                audience_type = incoming.audience_type,
                area = incoming.area,
                subarea = incoming.subarea,
                detail_area = incoming.detail_area,
                remarks = incoming.remarks,
                syllabus_flag = incoming.syllabus_flag,
                theory_hours = incoming.theory_hours,
                practice_hours = incoming.practice_hours,
                professor_affiliation = incoming.professor_affiliation,
                course_type = incoming.course_type,
                module_flag = incoming.module_flag,
                lecture_evaluation_flag = incoming.lecture_evaluation_flag,
                course_preview = incoming.course_preview,
                enrollment_limit = incoming.enrollment_limit
            """;

    private final Database database;
    private final AtomicLong revision = new AtomicLong();

    public CatalogDao(Database database) { this.database = database; }

    /** Changes whenever an import may have changed the catalog, so copies of it know they are out of date. */
    public long revision() { return revision.get(); }

    void changed() { revision.incrementAndGet(); }

    public void seedIfEmpty(ServletContext context, Gson gson) throws Exception {
        try (Connection connection = database.open()) {
            lockCatalog(connection);
            try {
                boolean needsCourses = isEmpty(connection, "SELECT 1 FROM course_section LIMIT 1");
                boolean needsDepartments = isEmpty(connection, "SELECT 1 FROM department LIMIT 1");
                if (!needsCourses && !needsDepartments) return;

                connection.setAutoCommit(false);
                try {
                    if (needsCourses) {
                        Catalog initial = readSeed(context, gson, "/assets/courses.json", Catalog.class);
                        store(connection, initial.courses());
                        context.log("Initial course catalog registered: " + initial.courses().size() + " sections");
                    }
                    if (needsDepartments) {
                        Department[] departments = readSeed(context, gson, "/WEB-INF/data/departments.json", Department[].class);
                        addDepartments(connection, List.of(departments));
                    }
                    connection.commit();
                } catch (Exception error) {
                    connection.rollback();
                    throw error;
                }
            } finally {
                unlockCatalog(connection);
            }
        }
    }

    static void lockCatalog(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT GET_LOCK(CONCAT(DATABASE(),'.catalog.seed'),10)");
             var acquired = statement.executeQuery()) {
            if (!acquired.next() || acquired.getInt(1) != 1) throw new SQLException("Could not acquire catalog lock");
        }
    }

    static void unlockCatalog(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT RELEASE_LOCK(CONCAT(DATABASE(),'.catalog.seed'))")) {
            statement.execute();
        }
    }

    private boolean isEmpty(Connection connection, String sql) throws SQLException {
        try (var statement = connection.prepareStatement(sql); var rows = statement.executeQuery()) {
            return !rows.next();
        }
    }

    private <T> T readSeed(ServletContext context, Gson gson, String path, Class<T> type) throws Exception {
        try (var input = context.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("Initial data is missing: " + path);
            return gson.fromJson(new InputStreamReader(input, StandardCharsets.UTF_8), type);
        }
    }

    static void store(Connection connection, List<Course> courses) throws SQLException {
        try (var section = connection.prepareStatement(UPSERT_SECTION);
             var time = connection.prepareStatement("""
                     INSERT INTO class_time(course_code,section_no,weekday,period_code,classroom) VALUES(?,?,?,?,?)
                     """)) {
            for (Course course : courses) {
                bindCourse(section, course);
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
    }

    private static void bindCourse(PreparedStatement section, Course course) throws SQLException {
        section.setString(1, course.code());
        section.setString(2, course.section());
        section.setString(3, course.name());
        section.setString(4, course.professor());
        section.setBigDecimal(5, course.credits());
        section.setObject(6, course.year());
        section.setString(7, course.category());
        section.setBoolean(8, course.offered());
        CourseSource source = course.source();
        section.setString(9, source.creditsText());
        section.setString(10, source.offeredText());
        section.setString(11, source.canceledText());
        section.setString(12, source.timetable());
        section.setString(13, source.targetYearText());
        section.setString(14, source.offeringCollege());
        section.setString(15, source.offeringDepartment());
        section.setString(16, source.offeringMajor());
        section.setString(17, source.gradeEvaluation());
        section.setString(18, source.lectureType());
        section.setString(19, source.teamTeachingFlag());
        section.setString(20, source.coreCompetency());
        section.setString(21, source.deliveryType());
        section.setString(22, source.passFlag());
        section.setString(23, source.teachingFlag());
        section.setString(24, source.audienceType());
        section.setString(25, source.area());
        section.setString(26, source.subarea());
        section.setString(27, source.detailArea());
        section.setString(28, source.remarks());
        section.setString(29, source.syllabusFlag());
        section.setString(30, source.theoryHours());
        section.setString(31, source.practiceHours());
        section.setString(32, source.professorAffiliation());
        section.setString(33, source.courseType());
        section.setString(34, source.moduleFlag());
        section.setString(35, source.lectureEvaluationFlag());
        section.setString(36, source.coursePreview());
        section.setString(37, source.enrollmentLimit());
    }

    static void addDepartments(Connection connection, List<Department> departments) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO department(college, department_name, major) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE major=department.major
                """)) {
            for (Department department : departments) {
                statement.setString(1, department.college());
                statement.setString(2, department.departmentName());
                statement.setString(3, department.major());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    public Catalog load() throws SQLException {
        try (var connection = database.open()) { return load(connection); }
    }

    public CatalogWithDepartments loadWithDepartments() throws SQLException {
        try (var connection = database.open()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            try {
                return new CatalogWithDepartments(load(connection), loadDepartments(connection));
            } finally {
                connection.rollback();
            }
        }
    }

    public List<Department> loadDepartments() throws SQLException {
        try (var connection = database.open()) {
            return loadDepartments(connection);
        }
    }

    private List<Department> loadDepartments(Connection connection) throws SQLException {
        List<Department> departments = new ArrayList<>();
        try (var statement = connection.prepareStatement("""
                SELECT college, department_name, major FROM department ORDER BY college, department_name, major
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                departments.add(new Department(rows.getString("college"), rows.getString("department_name"),
                        rows.getString("major")));
            }
        }
        return List.copyOf(departments);
    }

    public Catalog load(Connection connection) throws SQLException {
        Map<String, Course> courses = new LinkedHashMap<>();
        int maxPeriod = 9;
        String sql = "SELECT s.*,t.weekday,t.period_code,t.classroom FROM course_section s"
                + " LEFT JOIN class_time t ON t.course_code=s.course_code AND t.section_no=s.section_no"
                + " ORDER BY s.course_code,s.section_no,t.weekday,CAST(t.period_code AS UNSIGNED)";
        try (var statement = connection.prepareStatement(sql);
             var result = statement.executeQuery()) {
            var columns = result.getMetaData();
            boolean hasReferences = false;
            for (int column = 1; column <= columns.getColumnCount(); column++) {
                if (columns.getColumnLabel(column).equalsIgnoreCase("enrollment_limit")) {
                    hasReferences = true;
                    break;
                }
            }
            while (result.next()) {
                String key = result.getString("course_code") + ":" + result.getString("section_no");
                Course course = courses.get(key);
                if (course == null) {
                    int year = result.getInt("target_year");
                    Integer targetYear = result.wasNull() ? null : year;
                    course = new Course(result.getString("course_code"), result.getString("section_no"),
                            result.getString("course_name"), empty(result.getString("professor")),
                            result.getBigDecimal("credits"), targetYear, empty(result.getString("category")),
                            result.getBoolean("is_offered"), new ArrayList<>(), readSource(result, hasReferences));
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

    private static CourseSource readSource(ResultSet result, boolean hasReferences) throws SQLException {
        return new CourseSource(
                empty(result.getString("source_credits")), empty(result.getString("source_offered")),
                empty(result.getString("source_canceled")), empty(result.getString("source_timetable")),
                empty(result.getString("source_target_year")), empty(result.getString("offering_college")),
                empty(result.getString("offering_department")), empty(result.getString("offering_major")),
                empty(result.getString("grade_evaluation")), empty(result.getString("lecture_type")),
                empty(result.getString("team_teaching_flag")), empty(result.getString("core_competency")),
                empty(result.getString("delivery_type")), empty(result.getString("pass_flag")),
                empty(result.getString("teaching_flag")), empty(result.getString("audience_type")),
                empty(result.getString("area")), empty(result.getString("subarea")),
                empty(result.getString("detail_area")), empty(result.getString("remarks")),
                empty(result.getString("syllabus_flag")),
                reference(result, "theory_hours", hasReferences), reference(result, "practice_hours", hasReferences),
                reference(result, "professor_affiliation", hasReferences), reference(result, "course_type", hasReferences),
                reference(result, "module_flag", hasReferences), reference(result, "lecture_evaluation_flag", hasReferences),
                reference(result, "course_preview", hasReferences), reference(result, "enrollment_limit", hasReferences));
    }

    private static String reference(ResultSet result, String column, boolean hasReferences) throws SQLException {
        return hasReferences ? empty(result.getString(column)) : "";
    }

    private static String empty(String value) { return value == null ? "" : value; }
}
