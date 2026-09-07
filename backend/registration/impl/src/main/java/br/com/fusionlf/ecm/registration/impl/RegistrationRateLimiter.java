package br.com.fusionlf.ecm.registration.impl;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RegistrationRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RegistrationRateLimiter.class);
    static final int MAX_PER_IP_PER_MINUTE = 5;
    static final long RETRY_AFTER_SECONDS = 60L;
    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_KEYS_BEFORE_OPPORTUNISTIC_EVICT = 10_000;

    private final ConcurrentHashMap<String, Window> buckets = new ConcurrentHashMap<>();

    public void checkAllowed(String ip) {
        String key = ip == null || ip.isBlank() ? "unknown" : ip;
        Window window = buckets.computeIfAbsent(key, k -> new Window(System.currentTimeMillis()));
        if (!window.tryAcquire(MAX_PER_IP_PER_MINUTE, System.currentTimeMillis())) {
            throw new TooManyRequestsException("Too many registration attempts", RETRY_AFTER_SECONDS);
        }
        if (buckets.size() > MAX_KEYS_BEFORE_OPPORTUNISTIC_EVICT) {
            evictExpired();
        }
    }

    public boolean allow(String ip) {
        try {
            checkAllowed(ip);
            return true;
        } catch (BaseException e) {
            if (e.getHttpStatus() == HttpStatus.TOO_MANY_REQUESTS) {
                return false;
            }
            throw e;
        }
    }

    public void clear() {
        buckets.clear();
    }

    int size() {
        return buckets.size();
    }

    /**
     * Scheduled cleanup to prevent unbounded memory growth from spoofed
     * X-Forwarded-For values. Removes windows idle for over one window.
     * Requires @EnableScheduling (bootstrap).
     */
    @Scheduled(fixedDelay = 60_000)
    public void evictExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Window>> it = buckets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Window> entry = it.next();
            if (now - entry.getValue().getLastSeen() >= WINDOW_MILLIS) {
                it.remove();
            }
        }
        log.debug("RegistrationRateLimiter evictExpired: buckets={}", buckets.size());
    }

    static class Window {
        private long windowStart;
        private volatile long lastSeen;
        private final AtomicInteger count = new AtomicInteger(0);

        Window(long start) {
            this.windowStart = start;
            this.lastSeen = start;
        }

        synchronized boolean tryAcquire(int max, long now) {
            lastSeen = now;
            if (now - windowStart >= WINDOW_MILLIS) {
                windowStart = now;
                count.set(0);
            }
            return count.incrementAndGet() <= max;
        }

        long getLastSeen() {
            return lastSeen;
        }
    }
}
