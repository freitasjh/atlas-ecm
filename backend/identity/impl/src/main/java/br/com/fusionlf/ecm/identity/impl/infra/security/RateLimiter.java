package br.com.fusionlf.ecm.identity.impl.infra.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    private static final int IP_MAX_PER_MINUTE = 10;
    private static final int TOKEN_MAX_PER_MINUTE = 3;
    private static final long WINDOW_MILLIS = 60 * 1000L;

    private final ConcurrentHashMap<String, Deque<Long>> ipBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Deque<Long>> tokenBuckets = new ConcurrentHashMap<>();

    public boolean tryAcquireByIp(String ip) {
        if (ip == null || ip.isBlank()) {
            ip = "unknown";
        }
        return tryAcquire(ipBuckets, ip, IP_MAX_PER_MINUTE);
    }

    public boolean tryAcquireByToken(String tokenKey) {
        if (tokenKey == null || tokenKey.isBlank()) {
            tokenKey = "anonymous";
        }
        return tryAcquire(tokenBuckets, tokenKey, TOKEN_MAX_PER_MINUTE);
    }

    public boolean isAllowedByIp(String ip) {
        return tryAcquireByIp(ip);
    }

    public boolean isAllowedByToken(String tokenKey) {
        return tryAcquireByToken(tokenKey);
    }

    private boolean tryAcquire(ConcurrentHashMap<String, Deque<Long>> buckets, String key, int max) {
        long now = System.currentTimeMillis();
        Deque<Long> deque = buckets.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (deque) {
            // evict outside window
            while (!deque.isEmpty() && now - deque.peekFirst() > WINDOW_MILLIS) {
                deque.pollFirst();
            }
            if (deque.size() >= max) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }

    public void resetIp(String ip) {
        if (ip != null) {
            ipBuckets.remove(ip);
        }
    }

    public void resetToken(String tokenKey) {
        if (tokenKey != null) {
            tokenBuckets.remove(tokenKey);
        }
    }

    // For testing
    void clearAll() {
        ipBuckets.clear();
        tokenBuckets.clear();
    }

    /**
     * Scheduled cleanup to prevent unbounded memory growth.
     * Removes expired entries and empty buckets. Requires @EnableScheduling (bootstrap).
     * Runs every 5 minutes; also evicts on tryAcquire path.
     */
    @Scheduled(fixedDelay = 300_000)
    public void evictExpired() {
        long now = System.currentTimeMillis();
        evictExpiredBuckets(ipBuckets, now);
        evictExpiredBuckets(tokenBuckets, now);
        log.debug("RateLimiter evictExpired: ipBuckets={}, tokenBuckets={}", ipBuckets.size(), tokenBuckets.size());
    }

    private void evictExpiredBuckets(ConcurrentHashMap<String, Deque<Long>> buckets, long now) {
        Iterator<Map.Entry<String, Deque<Long>>> it = buckets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Deque<Long>> entry = it.next();
            Deque<Long> deque = entry.getValue();
            synchronized (deque) {
                while (!deque.isEmpty() && now - deque.peekFirst() > WINDOW_MILLIS) {
                    deque.pollFirst();
                }
                if (deque.isEmpty()) {
                    it.remove();
                }
            }
        }
    }
}
