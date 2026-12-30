package kr.ac.dju.timetable.dao;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import kr.ac.dju.timetable.config.Database;

public final class VisitDao {
    private final Database database;
    private final Set<String> uncounted;

    public record Totals(long visits, long accounts) {}

    /** @param uncounted student numbers left out of the total, separated by commas */
    public VisitDao(Database database, String uncounted) {
        this.database = database;
        this.uncounted = Set.copyOf(List.of(uncounted.strip().split("[\\s,]+")));
    }

    public boolean counts(String studentId) { return !uncounted.contains(studentId); }

    public void add() throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("UPDATE visit_total SET visits=visits+1 WHERE total_id=1")) {
            if (statement.executeUpdate() != 1) throw new SQLException("Visit total is not initialized");
        }
    }

    /** Takes back a visit that was counted before its student number was known. */
    public void remove() throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("UPDATE visit_total SET visits=visits-1 WHERE total_id=1 AND visits>0")) {
            statement.executeUpdate();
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
