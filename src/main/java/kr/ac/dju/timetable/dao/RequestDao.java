package kr.ac.dju.timetable.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import kr.ac.dju.timetable.config.Database;
import kr.ac.dju.timetable.service.AppException;

public final class RequestDao {
    public enum Status { RECEIVED, IN_PROGRESS, DONE }
    /** Times are epoch milliseconds. statusChangedAt is null until an administrator changes the status. */
    public record StudentRequest(String id, String studentId, String studentName, String title, String body,
                                 Status status, long createdAt, Long statusChangedAt) {}
    public record Listing(List<StudentRequest> requests, boolean truncated) {}
    private static final int MAX_OPEN = 10;
    private static final int MAX_LISTED = 500;
    private static final String SELECT = """
            SELECT r.request_id,r.student_id,s.name,r.title,r.body,r.status,
                   UNIX_TIMESTAMP(r.created_at)*1000 AS created_ms,
                   UNIX_TIMESTAMP(r.status_changed_at)*1000 AS changed_ms
            FROM student_request r JOIN student s ON s.student_id=r.student_id
            """;
    // Finished requests come last so that a long history never hides open ones.
    private static final String ORDER = " ORDER BY r.status='DONE', r.request_id DESC LIMIT " + (MAX_LISTED + 1);
    private final Database database;

    public RequestDao(Database database) { this.database = database; }

    public Listing findByStudent(String studentId) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement(SELECT + "WHERE r.student_id=?" + ORDER)) {
            statement.setString(1, studentId);
            return read(statement);
        }
    }

    public Listing findAll() throws SQLException {
        try (var connection = database.open(); var statement = connection.prepareStatement(SELECT + ORDER)) {
            return read(statement);
        }
    }

    public void create(String studentId, String title, String body) throws SQLException {
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                lockStudent(connection, studentId);
                try (var statement = connection.prepareStatement(
                        "SELECT COUNT(*) FROM student_request WHERE student_id=? AND status<>'DONE'")) {
                    statement.setString(1, studentId);
                    try (var result = statement.executeQuery()) {
                        result.next();
                        if (result.getInt(1) >= MAX_OPEN) {
                            throw new AppException(409, "처리 중인 요청은 " + MAX_OPEN + "개까지 등록할 수 있습니다.");
                        }
                    }
                }
                try (var statement = connection.prepareStatement(
                        "INSERT INTO student_request(student_id,title,body) VALUES(?,?,?)")) {
                    statement.setString(1, studentId);
                    statement.setString(2, title);
                    statement.setString(3, body);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public void delete(String studentId, long requestId) throws SQLException {
        try (var connection = database.open()) {
            try (var statement = connection.prepareStatement(
                    "DELETE FROM student_request WHERE request_id=? AND student_id=? AND status='RECEIVED'")) {
                statement.setLong(1, requestId);
                statement.setString(2, studentId);
                if (statement.executeUpdate() == 1) return;
            }
            try (var statement = connection.prepareStatement(
                    "SELECT 1 FROM student_request WHERE request_id=? AND student_id=?")) {
                statement.setLong(1, requestId);
                statement.setString(2, studentId);
                try (var result = statement.executeQuery()) {
                    if (result.next()) throw new AppException(409, "처리가 시작된 요청은 삭제할 수 없습니다.");
                    throw new AppException(404, "요청을 찾을 수 없습니다.");
                }
            }
        }
    }

    public void changeStatus(long requestId, Status status, Status expected) throws SQLException {
        try (var connection = database.open()) {
            try (var statement = connection.prepareStatement("UPDATE student_request"
                    + " SET status=?,status_changed_at=CURRENT_TIMESTAMP WHERE request_id=? AND status=?")) {
                statement.setString(1, status.name());
                statement.setLong(2, requestId);
                statement.setString(3, expected.name());
                if (statement.executeUpdate() == 1) return;
            }
            try (var statement = connection.prepareStatement("SELECT 1 FROM student_request WHERE request_id=?")) {
                statement.setLong(1, requestId);
                try (var result = statement.executeQuery()) {
                    if (result.next()) throw new AppException(409, "다른 창에서 상태가 변경됐습니다. 최신 상태를 확인하세요.");
                    throw new AppException(404, "작성자가 삭제한 요청입니다.");
                }
            }
        }
    }

    private void lockStudent(Connection connection, String studentId) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT 1 FROM student WHERE student_id=? FOR UPDATE")) {
            statement.setString(1, studentId);
            try (var result = statement.executeQuery()) {
                if (!result.next()) throw new AppException(401, "다시 로그인하세요.");
            }
        }
    }

    private Listing read(PreparedStatement statement) throws SQLException {
        List<StudentRequest> requests = new ArrayList<>();
        try (var result = statement.executeQuery()) {
            while (result.next()) {
                if (requests.size() == MAX_LISTED) return new Listing(requests, true);
                long changedAt = result.getLong("changed_ms");
                Long statusChangedAt = result.wasNull() ? null : changedAt;
                requests.add(new StudentRequest(Long.toString(result.getLong("request_id")),
                        result.getString("student_id"), result.getString("name"), result.getString("title"),
                        result.getString("body"), Status.valueOf(result.getString("status")),
                        result.getLong("created_ms"), statusChangedAt));
            }
        }
        return new Listing(requests, false);
    }
}
