package br.com.fusionlf.ecm.document.impl.events;

import br.com.fusionlf.ecm.document.api.events.FolderEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * In-process delivery of folder domain events (A2/BE-37), replacing the
 * logging-only {@code NoopFolderEventPublisher}. {@code FolderMoved} is the
 * event consumed by the move-reset flow.
 */
@Component("folderEventPublisher")
public class SpringFolderEventPublisher implements FolderEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SpringFolderEventPublisher.class);

    private final ApplicationEventPublisher delegate;

    public SpringFolderEventPublisher(ApplicationEventPublisher delegate) {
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
