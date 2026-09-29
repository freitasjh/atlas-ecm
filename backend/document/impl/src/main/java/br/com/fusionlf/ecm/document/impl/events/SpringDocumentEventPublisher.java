package br.com.fusionlf.ecm.document.impl.events;

import br.com.fusionlf.ecm.document.api.events.DocumentEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * In-process delivery of document domain events (A2/BE-37), replacing the
 * logging-only {@code NoopDocumentEventPublisher}.
 */
@Component("documentEventPublisher")
public class SpringDocumentEventPublisher implements DocumentEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SpringDocumentEventPublisher.class);

    private final ApplicationEventPublisher delegate;

    public SpringDocumentEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
    }

    @Override
    public void publish(Object event) {
        if (event == null) {
            return;
        }
        log.debug("domain_event={} payload={}", event.getClass().getSimpleName(), event);
        delegate.publishEvent(event);
    }
}
