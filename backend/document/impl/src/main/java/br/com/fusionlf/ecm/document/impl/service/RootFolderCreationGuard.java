package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.QuotaExceededException;
import br.com.fusionlf.ecm.commons.api.exceptions.RateLimitExceededException;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BE-20 / SEC-07 (ADR-024) — resource consumption of the collaborative tenant root.
 *
 * <p>ADR-024 turns the root into a folder every member can create in. That is a shared, per-tenant
 * resource, so a single member must not be able to fill it: the guard caps first-level folders at
 * {@value #MAX_ROOT_FOLDERS_PER_MEMBER} per member and {@value #MAX_ROOT_FOLDERS_PER_TENANT} per
 * tenant, and rate-limits creations to {@value #MAX_CREATIONS_PER_MINUTE} per minute per membership
 * (fixed window). Exceeding either answers {@code 429} with a machine code, never a silent
 * truncation.</p>
 *
 * <p>Counters are {@code (company_id, parent_id, created_by)} — the root is the parent of a
 * first-level folder, so the count is scoped to the node the create actually targets. The rate
 * window is in-process (the project's established rate-limit shape, {@code identity.RateLimiter}):
 * this repository has no Redis runtime wired for document, and an in-process window is enough for a
 * per-node creation guard. SPEC §12.6 announces Redis {@code INCR}/{@code EXPIRE}; the in-process
 * window is the declared deviation (A3, reported to the orchestrator), and it is the same shape the
 * identity and registration limiters already use in this repository.</p>
 *
 * <p>A2: the tenant-wide cap counts only collaborative folders. The provisioned personal area
 * ("Meus Documentos") is excluded — see {@link FolderRepository#countByCompanyAndParent} — so the cap
 * stays coherent with the per-member cap, which counts by {@code created_by} and never sees a
 * provisioned folder.</p>
 */
@Component
public class RootFolderCreationGuard {

    private static final Logger log = LoggerFactory.getLogger(RootFolderCreationGuard.class);

    public static final int MAX_ROOT_FOLDERS_PER_MEMBER = 50;
    public static final int MAX_ROOT_FOLDERS_PER_TENANT = 5_000;
    public static final int MAX_CREATIONS_PER_MINUTE = 30;

    private static final long WINDOW_MILLIS = 60_000L;

    /**
     * Eviction bound, mirroring {@code registration.RegistrationRateLimiter}: the window is keyed by
     * membership, and a tenant with many members would otherwise grow the map without a ceiling. The
     * cleanup removes windows idle for a whole window; it runs opportunistically once the map grows
     * past this many keys and on a fixed schedule.
     */
    private static final int MAX_KEYS_BEFORE_OPPORTUNISTIC_EVICT = 10_000;

    private final FolderRepository repository;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RootFolderCreationGuard(FolderRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
    }

    /**
     * Enforces the tenant/member quota and the creation rate for a first-level folder. Called inside
     * the creating transaction, after authorization and before the insert, so a refused create writes
     * nothing. {@code 429} for both refusals, with a distinct machine code each.
     */
    public void check(UUID companyId, UUID rootId, UUID creatorUserId, UUID creatorCompanyUserId) {
        long tenantCount = repository.countByCompanyAndParent(companyId, rootId);
        if (tenantCount >= MAX_ROOT_FOLDERS_PER_TENANT) {
            log.info("folder_action=ROOT_QUOTA_REFUSED company={} scope=TENANT count={}", companyId, tenantCount);
            throw new QuotaExceededException(QuotaExceededException.ROOT_FOLDER_QUOTA_EXCEEDED);
        }
        long memberCount = repository.countByCompanyAndParentAndCreatedBy(companyId, rootId, creatorUserId);
        if (memberCount >= MAX_ROOT_FOLDERS_PER_MEMBER) {
            log.info("folder_action=ROOT_QUOTA_REFUSED company={} scope=MEMBER count={}", companyId, memberCount);
            throw new QuotaExceededException(QuotaExceededException.ROOT_FOLDER_QUOTA_EXCEEDED);
        }
        if (!tryAcquire(rateKey(companyId, creatorCompanyUserId))) {
            log.info("folder_action=ROOT_RATE_LIMIT_REFUSED company={}", companyId);
            throw new RateLimitExceededException();
        }
        if (windows.size() > MAX_KEYS_BEFORE_OPPORTUNISTIC_EVICT) {
            evictExpired();
        }
    }

    private String rateKey(UUID companyId, UUID creatorCompanyUserId) {
        return companyId + ":" + (creatorCompanyUserId == null ? "anonymous" : creatorCompanyUserId);
    }

    private boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        Window window = windows.computeIfAbsent(key, ignored -> new Window(now));
        synchronized (window) {
            window.lastSeen = now;
            if (now - window.start >= WINDOW_MILLIS) {
                window.start = now;
                window.count = 0;
            }
            if (window.count >= MAX_CREATIONS_PER_MINUTE) {
                return false;
            }
            window.count++;
            return true;
        }
    }

    /**
     * Removes windows idle for a whole window, bounding the map when many memberships create in the
     * root. Requires {@code @EnableScheduling} (bootstrap). Mirrors
     * {@code registration.RegistrationRateLimiter.evictExpired}.
     */
    @Scheduled(fixedDelay = 60_000)
    public void evictExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Window>> it = windows.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Window> entry = it.next();
            if (now - entry.getValue().lastSeen >= WINDOW_MILLIS) {
                it.remove();
            }
        }
        log.debug("RootFolderCreationGuard evictExpired: windows={}", windows.size());
    }

    /**
     * Test seam only (mirrors {@code identity.RateLimiter.clearAll}): the window is process state and
     * must not leak between tests that reuse the same membership id.
     */
    public void reset() {
        windows.clear();
    }

    /** Number of live windows; package-private test seam, mirrors {@code RegistrationRateLimiter.size}. */
    int size() {
        return windows.size();
    }

    static final class Window {
        private long start;
        private volatile long lastSeen;
        private int count;

        Window(long start) {
            this.start = start;
            this.lastSeen = start;
        }
    }
}
