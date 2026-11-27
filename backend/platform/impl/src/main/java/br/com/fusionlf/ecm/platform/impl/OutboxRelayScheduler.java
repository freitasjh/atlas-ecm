package br.com.fusionlf.ecm.platform.impl;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Objects;

public class OutboxRelayScheduler {

    private final OutboxRelayService relayService;
    private final boolean enabled;

    public OutboxRelayScheduler(OutboxRelayService relayService,
                                @Value("${atlas.outbox.enabled:true}") boolean enabled) {
        this.relayService = Objects.requireNonNull(relayService, "relayService must not be null");
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${atlas.outbox.poll-interval-ms:5000}")
    public void relayScheduledBatch() {
        if (enabled) {
            relayService.relayBatch();
        }
    }
}
