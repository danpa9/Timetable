package kr.ac.dju.timetable.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks which signed-in accounts were active recently. Kept in memory, so it starts again when the app restarts. */
public final class VisitTracker {
    private static final Duration ACTIVE_WINDOW = Duration.ofMinutes(10);
    private final Clock clock;
    private final Map<String, Instant> lastSeen = new ConcurrentHashMap<>();

    public VisitTracker(Clock clock) { this.clock = clock; }

    public void seen(String studentId) { lastSeen.put(studentId, clock.instant()); }

    public void left(String studentId) { lastSeen.remove(studentId); }

    public int activeCount() {
        Instant oldest = clock.instant().minus(ACTIVE_WINDOW);
        lastSeen.values().removeIf(time -> time.isBefore(oldest));
        return lastSeen.size();
    }
}
