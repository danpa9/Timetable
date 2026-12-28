package kr.ac.dju.timetable.service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Counts failed logins in memory. Counters reset when the application restarts. */
public final class LoginLimiter {
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(10);
    private static final int MAX_PER_ADDRESS_AND_STUDENT = 5;
    // Campus users can share one address, so its limit is higher than the limit for a single student.
    private static final int MAX_PER_ADDRESS = 50;
    private static final int MAX_PER_STUDENT = 30;

    private static final class Counter {
        private final long startedAt;
        private int attempts;

        private Counter(long startedAt) { this.startedAt = startedAt; }
    }

    private final Map<String, Counter> counters = new HashMap<>();
    private final LongSupplier clock;
    private long lastCleanup;

    public LoginLimiter() { this(System::nanoTime); }

    LoginLimiter(LongSupplier clock) {
        this.clock = clock;
        lastCleanup = clock.getAsLong();
    }

    /** Reserves an attempt before the password is checked, so parallel requests cannot exceed the limit. */
    public synchronized void begin(String address, String studentId) {
        long now = clock.getAsLong();
        if (now - lastCleanup >= TimeUnit.MINUTES.toNanos(1)) {
            counters.values().removeIf(counter -> now - counter.startedAt >= WINDOW);
            lastCleanup = now;
        }
        long wait = Math.max(remaining(pairKey(address, studentId), MAX_PER_ADDRESS_AND_STUDENT, now),
                Math.max(remaining(addressKey(address), MAX_PER_ADDRESS, now),
                        remaining(studentKey(studentId), MAX_PER_STUDENT, now)));
        if (wait > 0) {
            long minutes = Math.ceilDiv(wait, TimeUnit.MINUTES.toNanos(1));
            throw new AppException(429, "로그인 시도가 너무 많습니다. " + minutes + "분 후 다시 시도하세요.");
        }
        add(pairKey(address, studentId), now);
        add(addressKey(address), now);
        add(studentKey(studentId), now);
    }

    public synchronized void succeeded(String address, String studentId) {
        counters.remove(pairKey(address, studentId));
        release(addressKey(address));
        release(studentKey(studentId));
    }

    /** Returns the reserved attempt when the password could not be checked, for example during a DB failure. */
    public synchronized void cancelled(String address, String studentId) {
        release(pairKey(address, studentId));
        release(addressKey(address));
        release(studentKey(studentId));
    }

    private long remaining(String key, int max, long now) {
        Counter counter = counters.get(key);
        if (counter == null) return 0;
        long left = WINDOW - (now - counter.startedAt);
        if (left <= 0) {
            counters.remove(key);
            return 0;
        }
        return counter.attempts >= max ? left : 0;
    }

    private void add(String key, long now) {
        counters.computeIfAbsent(key, ignored -> new Counter(now)).attempts++;
    }

    private void release(String key) {
        Counter counter = counters.get(key);
        if (counter != null && --counter.attempts <= 0) counters.remove(key);
    }

    private static String pairKey(String address, String studentId) { return "pair:" + studentId + ":" + address; }
    private static String addressKey(String address) { return "address:" + address; }
    private static String studentKey(String studentId) { return "student:" + studentId; }
}
