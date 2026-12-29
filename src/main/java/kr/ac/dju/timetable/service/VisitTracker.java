package kr.ac.dju.timetable.service;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Counts signed-in accounts. Recent activity is kept in memory, so it starts again when the app restarts. */
public final class VisitTracker {
    private static final Duration ACTIVE_WINDOW = Duration.ofMinutes(10);
    private final Recorder recorder;
    private final Clock clock;
    private final Map<String, Instant> lastSeen = new ConcurrentHashMap<>();
    private final Map<String, LocalDate> recorded = new ConcurrentHashMap<>();

    public VisitTracker(Recorder recorder, Clock clock) {
        this.recorder = recorder;
        this.clock = clock;
    }

    public void seen(String studentId) throws SQLException {
        lastSeen.put(studentId, clock.instant());
        LocalDate today = LocalDate.now(clock);
        if (today.equals(recorded.put(studentId, today))) return;
        try {
            recorder.record(studentId, today);
        } catch (SQLException | RuntimeException error) {
            recorded.remove(studentId); // The next request tries again.
            throw error;
        }
    }

    public void left(String studentId) { lastSeen.remove(studentId); }

    public int activeCount() {
        Instant oldest = clock.instant().minus(ACTIVE_WINDOW);
        lastSeen.values().removeIf(time -> time.isBefore(oldest));
        return lastSeen.size();
    }

    @FunctionalInterface
    public interface Recorder { void record(String studentId, LocalDate day) throws SQLException; }
}
