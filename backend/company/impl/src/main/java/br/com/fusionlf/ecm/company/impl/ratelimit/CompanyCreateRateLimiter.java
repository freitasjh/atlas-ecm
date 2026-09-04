package br.com.fusionlf.ecm.company.impl.ratelimit;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class CompanyCreateRateLimiter {

    private static final int MAX_PER_IP_PER_MINUTE = 10;
    private static final int MAX_PER_USER_PER_MINUTE = 3;
    private static final long WINDOW_MILLIS = 60_000L;

    private final ConcurrentHashMap<String, Window> ipBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Window> userBuckets = new ConcurrentHashMap<>();

    public void checkAllowed(String ip, String userId) {
        long now = System.currentTimeMillis();

        if (ip != null && !ip.isBlank()) {
            Window window = ipBuckets.computeIfAbsent(ip, k -> new Window(now));
            if (!window.tryAcquire(MAX_PER_IP_PER_MINUTE, now)) {
                throw new BaseException("Rate limit exceeded for IP: too many company creation attempts", HttpStatus.TOO_MANY_REQUESTS);
            }
        }

        if (userId != null && !userId.isBlank()) {
            Window window = userBuckets.computeIfAbsent(userId, k -> new Window(now));
            if (!window.tryAcquire(MAX_PER_USER_PER_MINUTE, now)) {
                throw new BaseException("Rate limit exceeded for user: too many company creation attempts", HttpStatus.TOO_MANY_REQUESTS);
            }
        }
    }

    void checkAllowedForTest(String ip, String userId, long now) {
        if (ip != null && !ip.isBlank()) {
            Window window = ipBuckets.computeIfAbsent(ip, k -> new Window(now));
            if (!window.tryAcquire(MAX_PER_IP_PER_MINUTE, now)) {
                throw new BaseException("Rate limit exceeded for IP", HttpStatus.TOO_MANY_REQUESTS);
            }
        }
        if (userId != null && !userId.isBlank()) {
            Window window = userBuckets.computeIfAbsent(userId, k -> new Window(now));
            if (!window.tryAcquire(MAX_PER_USER_PER_MINUTE, now)) {
                throw new BaseException("Rate limit exceeded for user", HttpStatus.TOO_MANY_REQUESTS);
            }
        }
    }

    public boolean allow(String ip) {
        try {
            checkAllowed(ip, null);
            return true;
        } catch (BaseException e) {
            return false;
        }
    }

    public boolean allow(String ip, String userId) {
        try {
            checkAllowed(ip, userId);
            return true;
        } catch (BaseException e) {
            return false;
        }
    }

    public void clear() {
        ipBuckets.clear();
        userBuckets.clear();
    }

    static class Window {
        private long windowStart;
        private final AtomicInteger count = new AtomicInteger(0);

        Window(long start) {
            this.windowStart = start;
            this.count.set(0);
        }

        synchronized boolean tryAcquire(int max, long now) {
            if (now - windowStart >= WINDOW_MILLIS) {
                windowStart = now;
                count.set(0);
            }
            int current = count.incrementAndGet();
            return current <= max;
        }

        synchronized void resetIfExpired(long now) {
            if (now - windowStart >= WINDOW_MILLIS) {
                windowStart = now;
                count.set(0);
            }
        }
    }
}
