package br.com.fusionlf.ecm.platform.api;

public interface AsyncDomainEventPublisher {

    void publish(OutboundEvent event);
}
