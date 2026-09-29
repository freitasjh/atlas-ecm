package br.com.fusionlf.ecm.commons.api.events;

public interface DomainEventPublisher {

    void publish(Object event);
}
