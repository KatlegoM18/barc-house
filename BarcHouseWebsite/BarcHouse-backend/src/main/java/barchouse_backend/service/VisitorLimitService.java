package barchouse_backend.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple per-visitor limits for the public forms, e.g. at most 3
 * applications per hour from one internet connection.
 *
 * Kept in memory: limits reset when the backend restarts, which is fine
 * for stopping bursts of spam.
 *
 * When the backend is hosted behind a proxy, visitors' real addresses
 * arrive in a forwarding header; see the note in application.properties.
 */
@Service
public class VisitorLimitService {

    private static final Duration WINDOW = Duration.ofHours(1);

    // "form:visitor" -> times of recent submissions
    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();


    // ==========================================
    // CAN THIS VISITOR SUBMIT AGAIN?
    // ==========================================

    public boolean isAllowed(String form, String visitor, int maxPerHour) {

        Deque<Instant> times = recent.get(key(form, visitor));

        if (times == null) {
            return true;
        }

        synchronized (times) {
            dropOld(times);
            return times.size() < maxPerHour;
        }
    }


    // ==========================================
    // COUNT A SUBMISSION
    // ==========================================

    public void record(String form, String visitor) {

        Deque<Instant> times =
                recent.computeIfAbsent(key(form, visitor), k -> new ArrayDeque<>());

        synchronized (times) {
            dropOld(times);
            times.addLast(Instant.now());
        }

        // Keep memory small: forget visitors with nothing recent
        if (recent.size() > 5000) {
            recent.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    dropOld(entry.getValue());
                    return entry.getValue().isEmpty();
                }
            });
        }
    }


    // For tests
    public void clear() {
        recent.clear();
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private static String key(String form, String visitor) {
        return form + ":" + (visitor == null ? "unknown" : visitor);
    }

    private static void dropOld(Deque<Instant> times) {
        Instant cutoff = Instant.now().minus(WINDOW);
        while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
            times.pollFirst();
        }
    }
}
