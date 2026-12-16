package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Objects;

/**
 * Scheduler tick for the retention purge (RT-007, mirror of
 * {@code OutboxRelayScheduler}): no {@code @Component} — registered as a
 * {@code @Bean} by {@code RetentionPurgeConfiguration} so the bean is always
 * present and the {@code enabled} gate lives here ({@code runScheduledOnce}
 * also no-ops when disabled). {@code fixedDelay} only — a slow run never
 * overlaps itself, and tests exercise the service directly, never the clock.
 */
public class RetentionPurgeScheduler {

    private final RetentionPurgeService purgeService;
    private final boolean enabled;

    public RetentionPurgeScheduler(RetentionPurgeService purgeService,
                                   @Value("${atlas.retention.enabled:false}") boolean enabled) {
        this.purgeService = Objects.requireNonNull(purgeService, "purgeService must not be null");
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${atlas.retention.poll-interval-ms:3600000}")
    public void runScheduled() {
        if (enabled) {
            purgeService.runScheduledOnce();
        }
    }
}
