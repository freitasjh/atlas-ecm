package br.com.fusionlf.ecm.document.impl.infra.ratelimit;

import br.com.fusionlf.ecm.document.api.exception.RateLimitedException;
import br.com.fusionlf.ecm.document.api.port.UploadRateLimiter;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

@Component
public class DocumentUploadRateLimiter implements UploadRateLimiter {

    private static final int MAX_PER_MINUTE = 5;
    private static final long WINDOW_MS = 60_000L;

    private final ConcurrentHashMap<String, ConcurrentLinkedDeque<Long>> buckets = new ConcurrentHashMap<>();

    @Override
    public void check(UUID userId, UUID companyId) {
        String key = userId + "|" + companyId;
        long now = System.currentTimeMillis();
        ConcurrentLinkedDeque<Long> bucket = buckets.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());
        synchronized (bucket) {
            while (!bucket.isEmpty() && now - bucket.peekFirst() > WINDOW_MS) {
                bucket.pollFirst();
            }
            if (bucket.size() >= MAX_PER_MINUTE) {
                long retryAfter = (WINDOW_MS - (now - bucket.peekFirst())) / 1000 + 1;
                throw new RateLimitedException("RATE_LIMITED: upload quota exceeded", Math.max(retryAfter, 1));
            }
            bucket.addLast(now);
        }
    }

    void clear() {
        buckets.clear();
    }
}
