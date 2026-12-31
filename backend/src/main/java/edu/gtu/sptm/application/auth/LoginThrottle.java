package edu.gtu.sptm.application.auth;

import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits password guessing (FR-3): after {@value #MAX_FAILURES} failed logins within 15 minutes for one
 * account and IP address, further attempts get 429 until the oldest failure is 15 minutes old.
 * Unknown e-mails are counted the same way, so the limit does not reveal which accounts exist.
 * <p>
 * Kept in memory: with several API instances each one counts on its own.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** Above this many tracked keys, expired ones are removed. */
    private static final int CLEANUP_SIZE = 10_000;

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    public void check(String email, String ip) {
        Instant now = clock.instant();
        Deque<Instant> left = failures.computeIfPresent(key(email, ip), (k, times) -> expire(times, now));
        if (left != null && left.size() >= MAX_FAILURES) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Too many failed logins; try again in 15 minutes");
        }
    }

    public void failed(String email, String ip) {
        Instant now = clock.instant();
        if (failures.size() > CLEANUP_SIZE) {
            failures.keySet().forEach(k -> failures.computeIfPresent(k, (x, times) -> expire(times, now)));
        }
        failures.compute(key(email, ip), (k, times) -> {
            Deque<Instant> updated = times == null ? new ArrayDeque<>() : new ArrayDeque<>(times);
            updated.addLast(now);
            return updated;
        });
    }

    public void succeeded(String email, String ip) {
        failures.remove(key(email, ip));
    }

    /** A new deque without the old failures; null (= remove the key) when none are left. */
    private static Deque<Instant> expire(Deque<Instant> times, Instant now) {
        Deque<Instant> live = new ArrayDeque<>(times);
        while (!live.isEmpty() && !live.peekFirst().plus(WINDOW).isAfter(now)) {
            live.removeFirst();
        }
        return live.isEmpty() ? null : live;
    }

    private static String key(String email, String ip) {
        return email.trim().toLowerCase() + "|" + ip;
    }
}
