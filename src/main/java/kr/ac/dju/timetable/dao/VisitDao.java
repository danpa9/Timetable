package kr.ac.dju.timetable.dao;

import java.sql.SQLException;
import kr.ac.dju.timetable.config.Database;

public final class VisitDao {
    private final Database database;

    public record Totals(long visits, long accounts) {}

    public VisitDao(Database database) { this.database = database; }

    public void add() throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("UPDATE visit_total SET visits=visits+1 WHERE total_id=1")) {
            if (statement.executeUpdate() != 1) throw new SQLException("Visit total is not initialized");
        }
    }

    public Totals totals() throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement(
                     "SELECT visits,(SELECT COUNT(*) FROM student) FROM visit_total WHERE total_id=1");
             var result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Visit total is not initialized");
            return new Totals(result.getLong(1), result.getLong(2));
        }
    }
}
