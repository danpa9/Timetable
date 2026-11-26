package kr.ac.dju.timetable.dao;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.model.Student;
import kr.ac.dju.timetable.service.AppException;
import kr.ac.dju.timetable.service.Passwords;

public final class StudentDao {
    private final Database database;

    public StudentDao(Database database) { this.database = database; }

    public Student register(String studentId, String password, String name, int grade, String major)
            throws SQLException, GeneralSecurityException {
        Student student = new Student(studentId, name, grade, major, "STUDENT");
        String hash = Passwords.hash(password);
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.prepareStatement(
                        "INSERT INTO student(student_id,password_hash,name,grade,major) VALUES(?,?,?,?,?)")) {
                    statement.setString(1, studentId);
                    statement.setString(2, hash);
                    statement.setString(3, name);
                    statement.setInt(4, grade);
                    statement.setString(5, major);
                    statement.executeUpdate();
                }
                try (var statement = connection.prepareStatement("INSERT INTO timetable(student_id,name) VALUES(?,?)")) {
                    statement.setString(1, studentId);
                    statement.setString(2, "기본 시간표");
                    statement.executeUpdate();
                }
                connection.commit();
                return student;
            } catch (SQLException error) {
                connection.rollback();
                if (error.getErrorCode() == 1062) throw new AppException(409, "이미 가입된 학번입니다.");
                throw error;
            }
        }
    }

    public Student authenticate(String studentId, String password) throws SQLException, GeneralSecurityException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("SELECT * FROM student WHERE student_id=?")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                if (!result.next() || !Passwords.verify(password, result.getString("password_hash"))) {
                    throw new AppException(401, "학번 또는 비밀번호를 확인하세요.");
                }
                return new Student(result.getString("student_id"), result.getString("name"),
                        result.getInt("grade"), result.getString("major"), result.getString("role"));
            }
        }
    }

    public Student findById(String studentId) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("SELECT student_id,name,grade,major,role FROM student WHERE student_id=?")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                return result.next() ? new Student(result.getString("student_id"), result.getString("name"),
                        result.getInt("grade"), result.getString("major"), result.getString("role")) : null;
            }
        }
    }
}
