package kr.ac.dju.timetable.dao;

import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.model.AdditionalMajor;
import kr.ac.dju.timetable.model.Department;
import kr.ac.dju.timetable.model.Student;
import kr.ac.dju.timetable.service.AppException;
import kr.ac.dju.timetable.service.Passwords;

public final class StudentDao {
    private final Database database;

    public StudentDao(Database database) { this.database = database; }

    public Student register(String studentId, String password, String name, int grade, Department requested)
            throws SQLException, GeneralSecurityException {
        String hash = Passwords.hash(password);
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                Department affiliation = resolveAffiliation(connection, requested);
                String major = studentMajor(affiliation);
                try (var statement = connection.prepareStatement(
                        "INSERT INTO student(student_id,password_hash,name,grade,major,college,department_name) VALUES(?,?,?,?,?,?,?)")) {
                    statement.setString(1, studentId);
                    statement.setString(2, hash);
                    statement.setString(3, name);
                    statement.setInt(4, grade);
                    statement.setString(5, major);
                    statement.setString(6, affiliation.college());
                    statement.setString(7, affiliation.departmentName());
                    statement.executeUpdate();
                }
                try (var statement = connection.prepareStatement("INSERT INTO timetable(student_id,name) VALUES(?,?)")) {
                    statement.setString(1, studentId);
                    statement.setString(2, "기본 시간표");
                    statement.executeUpdate();
                }
                connection.commit();
                return new Student(studentId, name, grade, major, "STUDENT", affiliation.college(),
                        affiliation.departmentName(), List.of());
            } catch (SQLException error) {
                connection.rollback();
                if (error.getErrorCode() == 1062) throw new AppException(409, "이미 사용 중인 아이디입니다. 다른 아이디를 입력하세요.");
                throw error;
            } catch (RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public Student authenticate(String studentId, String password) throws SQLException, GeneralSecurityException {
        // The connection is returned before the password check, which is slow and may wait for its turn.
        String hash = passwordHash(studentId);
        Student student = Passwords.verify(password, hash) ? findById(studentId) : null;
        if (student == null) throw new AppException(401, "아이디 또는 비밀번호를 확인하세요.");
        return student;
    }

    private String passwordHash(String studentId) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("SELECT password_hash FROM student WHERE student_id=?")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    public Student findById(String studentId) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("""
                     SELECT student_id,name,grade,major,role,college,department_name FROM student WHERE student_id=?
                     """)) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                return result.next() ? readStudent(result, additionalMajors(connection, studentId)) : null;
            }
        }
    }

    public void saveAffiliation(String studentId, Department requested) throws SQLException {
        try (var connection = database.open()) {
            Department affiliation = resolveAffiliation(connection, requested);
            try (var statement = connection.prepareStatement(
                    "UPDATE student SET college=?,department_name=?,major=? WHERE student_id=?")) {
                statement.setString(1, affiliation.college());
                statement.setString(2, affiliation.departmentName());
                statement.setString(3, studentMajor(affiliation));
                statement.setString(4, studentId);
                statement.executeUpdate();
            }
        }
    }

    public void saveProfile(String studentId, int grade, Department requested, List<AdditionalMajor> additional)
            throws SQLException {
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                Department affiliation = resolveAffiliation(connection, requested);
                try (var statement = connection.prepareStatement(
                        "UPDATE student SET grade=?,college=?,department_name=?,major=? WHERE student_id=?")) {
                    statement.setInt(1, grade);
                    statement.setString(2, affiliation.college());
                    statement.setString(3, affiliation.departmentName());
                    statement.setString(4, studentMajor(affiliation));
                    statement.setString(5, studentId);
                    statement.executeUpdate();
                }
                replaceAdditionalMajors(connection, studentId, affiliation, additional);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public void savePassword(String studentId, String password) throws SQLException, GeneralSecurityException {
        String hash = Passwords.hash(password);
        try (var connection = database.open();
             var statement = connection.prepareStatement("UPDATE student SET password_hash=? WHERE student_id=?")) {
            statement.setString(1, hash);
            statement.setString(2, studentId);
            statement.executeUpdate();
        }
    }

    private void replaceAdditionalMajors(Connection connection, String studentId, Department primary,
                                         List<AdditionalMajor> additional) throws SQLException {
        try (var statement = connection.prepareStatement("DELETE FROM student_additional_major WHERE student_id=?")) {
            statement.setString(1, studentId);
            statement.executeUpdate();
        }
        var used = new HashSet<Department>();
        used.add(primary);
        try (var statement = connection.prepareStatement("""
                INSERT INTO student_additional_major(student_id,major_type,college,department_name,major)
                VALUES(?,?,?,?,?)
                """)) {
            for (AdditionalMajor item : additional) {
                Department affiliation = resolveAffiliation(connection,
                        new Department(item.college(), item.departmentName(), item.major()));
                if (!used.add(affiliation)) {
                    throw new AppException(400, "주전공, 복수전공, 부전공은 서로 다른 전공으로 선택하세요.");
                }
                statement.setString(1, studentId);
                statement.setString(2, item.type());
                statement.setString(3, affiliation.college());
                statement.setString(4, affiliation.departmentName());
                statement.setString(5, affiliation.major());
                statement.executeUpdate();
            }
        }
    }

    private List<AdditionalMajor> additionalMajors(Connection connection, String studentId) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT major_type,college,department_name,major FROM student_additional_major
                WHERE student_id=? ORDER BY major_type,college,department_name,major
                """)) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                List<AdditionalMajor> majors = new ArrayList<>();
                while (result.next()) {
                    majors.add(new AdditionalMajor(result.getString("major_type"), result.getString("college"),
                            result.getString("department_name"), result.getString("major")));
                }
                return List.copyOf(majors);
            }
        }
    }

    private Department resolveAffiliation(Connection connection, Department requested) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT d.college,d.department_name,d.major FROM department d
                WHERE d.college=? AND d.department_name=? AND d.major=?
                AND (d.major<>'' OR NOT EXISTS (
                    SELECT 1 FROM department other
                    WHERE other.college=d.college AND other.department_name=d.department_name AND other.major<>''
                ))
                """)) {
            statement.setString(1, requested.college());
            statement.setString(2, requested.departmentName());
            statement.setString(3, requested.major());
            try (var result = statement.executeQuery()) {
                if (!result.next()) throw new AppException(400, "단과대학, 학과·학부와 해당 전공을 다시 선택하세요.");
                return new Department(result.getString("college"), result.getString("department_name"),
                        result.getString("major"));
            }
        }
    }

    private String studentMajor(Department affiliation) {
        return affiliation.major().isEmpty() ? affiliation.departmentName() : affiliation.major();
    }

    private Student readStudent(ResultSet result, List<AdditionalMajor> additionalMajors) throws SQLException {
        return new Student(result.getString("student_id"), result.getString("name"), result.getInt("grade"),
                result.getString("major"), result.getString("role"), result.getString("college"),
                result.getString("department_name"), additionalMajors);
    }
}
