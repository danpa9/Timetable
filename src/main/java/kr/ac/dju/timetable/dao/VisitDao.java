package kr.ac.dju.timetable.dao;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import kr.ac.dju.timetable.config.Database;

public final class VisitDao {
    private final Database database;
    private final Set<String> uncounted;

    public record Totals(long visits, long accounts) {}

    /** @param uncounted account IDs left out of the total, separated by commas */
    public VisitDao(Database database, String uncounted) {
        this.database = database;
        this.uncounted = Set.copyOf(List.of(uncounted.strip().split("[\\s,]+")));
    }

    /** Counts one login, unless the account is left out of the total. */
    public void add(String studentId) throws SQLException {
        if (uncounted.contains(studentId)) return;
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
