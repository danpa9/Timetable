package kr.ac.dju.timetable.dao;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import kr.ac.dju.timetable.config.Database;

public final class VisitDao {
    private final Database database;

    public VisitDao(Database database) { this.database = database; }

    /** Adds one visit unless this account was already counted on the given day. */
    public void record(String studentId, LocalDate day) throws SQLException {
        try (var connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                total(connection, true); // The locked total row makes simultaneous first visits wait for each other.
                int added;
                // IGNORE also skips a session whose account no longer exists.
                try (var statement = connection.prepareStatement(
                        "INSERT IGNORE INTO daily_visitor(visit_date,student_id) VALUES(?,?)")) {
                    statement.setString(1, day.toString());
                    statement.setString(2, studentId);
                    added = statement.executeUpdate();
                }
                if (added == 1) {
                    try (var statement = connection.prepareStatement("UPDATE visit_total SET visits=visits+1 WHERE total_id=1")) {
                        statement.executeUpdate();
                    }
                }
                try (var statement = connection.prepareStatement("DELETE FROM daily_visitor WHERE visit_date<?")) {
                    statement.setString(1, day.toString());
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public long total() throws SQLException {
        try (var connection = database.open()) { return total(connection, false); }
    }

    private long total(Connection connection, boolean lock) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT visits FROM visit_total WHERE total_id=1" + (lock ? " FOR UPDATE" : ""));
             var result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Visit total is not initialized");
            return result.getLong(1);
        }
    }
}
