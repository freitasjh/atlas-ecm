package br.com.fusionlf.ecm.identity.impl.infra.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class LoginAttemptService {

    private static final Logger log = LoggerFactory.getLogger(LoginAttemptService.class);
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCK_TTL_MILLIS = 15 * 60 * 1000L;

    private static class Attempt {
        final AtomicInteger count = new AtomicInteger(0);
        volatile long firstFailureAt = 0L;
        volatile long lockUntil = 0L;
    }

    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();

    public boolean isLocked(String email) {
        if (email == null) {
            return false;
        }
        String key = email.toLowerCase();
        Attempt a = attempts.get(key);
        if (a == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (a.lockUntil > 0 && now < a.lockUntil) {
            return true;
        }
        // expired lock → reset
        if (a.lockUntil > 0 && now >= a.lockUntil) {
            attempts.remove(key);
            return false;
        }
        // expired window without lock
        if (a.firstFailureAt > 0 && now - a.firstFailureAt > LOCK_TTL_MILLIS) {
            attempts.remove(key);
            return false;
        }
        return false;
    }

    public void recordFailure(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String key = email.toLowerCase();
        long now = System.currentTimeMillis();
        attempts.compute(key, (k, existing) -> {
            if (existing == null) {
                Attempt a = new Attempt();
                a.count.set(1);
                a.firstFailureAt = now;
                return a;
            }
            // window expired -> reset
            if (now - existing.firstFailureAt > LOCK_TTL_MILLIS) {
                existing.count.set(1);
                existing.firstFailureAt = now;
                existing.lockUntil = 0L;
                return existing;
            }
            int c = existing.count.incrementAndGet();
            if (c >= MAX_ATTEMPTS) {
                existing.lockUntil = now + LOCK_TTL_MILLIS;
            }
            return existing;
        });
    }

    public void reset(String email) {
        if (email == null) {
            return;
        }
        attempts.remove(email.toLowerCase());
    }

    public int getAttempts(String email) {
        if (email == null) {
            return 0;
        }
        Attempt a = attempts.get(email.toLowerCase());
        return a == null ? 0 : a.count.get();
    }

    /**
     * Scheduled cleanup to prevent unbounded memory growth.
     * Removes entries whose lock/window expired. Requires @EnableScheduling (bootstrap).
     */
    @Scheduled(fixedDelay = 300_000)
    public void evictExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Attempt>> it = attempts.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Attempt> entry = it.next();
            Attempt a = entry.getValue();
            boolean expiredLock = a.lockUntil > 0 && now >= a.lockUntil;
            boolean expiredWindow = a.firstFailureAt > 0 && now - a.firstFailureAt > LOCK_TTL_MILLIS;
            if (expiredLock || expiredWindow) {
                it.remove();
            } else if (a.lockUntil == 0 && a.firstFailureAt == 0) {
                it.remove();
            }
        }
        log.debug("LoginAttemptService evictExpired: size={}", attempts.size());
    }
}
