package br.com.fusionlf.ecm.audit.impl;

import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeService;
import br.com.fusionlf.ecm.audit.impl.service.RetentionPurgeScheduler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Retention purge beans (RT-007, mirror of {@code OutboxRelayConfiguration}):
 * the scheduler is always present (no {@code @ConditionalOnProperty}); the
 * {@code atlas.retention.enabled} gate decides whether a tick does anything.
 * No {@code @ConfigurationProperties} (SPEC section 8.2/NFR-03) — plain
 * {@code @Value} with the frozen defaults {@code enabled=false},
 * {@code dry-run=true}, {@code batch-size=500}, {@code poll-interval-ms=3600000}.
 *
 * <p>{@link RetentionPurgeService} itself is a {@code @Service} — component
 * scanning registers it; this configuration only wires the scheduler shell.
 */
@Configuration
public class RetentionPurgeConfiguration {

    @Bean
    public RetentionPurgeScheduler retentionPurgeScheduler(
            RetentionPurgeService purgeService,
            @Value("${atlas.retention.enabled:false}") boolean enabled) {
        return new RetentionPurgeScheduler(purgeService, enabled);
    }
}
