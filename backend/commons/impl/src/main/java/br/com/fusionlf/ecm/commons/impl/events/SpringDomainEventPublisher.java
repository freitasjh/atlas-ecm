package br.com.fusionlf.ecm.commons.impl.events;

import br.com.fusionlf.ecm.commons.api.events.DomainEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * The single in-process adapter for {@link DomainEventPublisher}, delivering
 * domain events to the Spring {@link ApplicationEventPublisher} so
 * {@code @EventListener} methods actually run (membership revocation, ACL
 * grant reset, tenant root grant, audit, future cache invalidation).
 *
 * <p>This class is the <strong>only</strong> implementation of the
 * {@code commons/api} port in the whole application. It used to exist as three
 * byte-identical copies — one per bounded context (organization, metadata,
 * access-control) — each registered under its own bean name. Since the bodies
 * were identical and every consumer injected the port by type with no
 * {@code @Qualifier}, the copies provided no bounded-context isolation: they
 * only made the bean ambiguous, and the context refused to start
 * ({@code NoUniqueBeanDefinitionException}).
 *
 * <p><strong>Rule going forward:</strong> a port declared in {@code commons/api}
 * is shared infrastructure. Its adapter belongs here, in {@code commons/impl},
 * as a single bean. Copying it into a bounded context is only legitimate when
 * the behavior actually differs (a different transport, a per-context filter,
 * a no-op in tests) — in which case the copies must be distinguishable by name
 * and looked up by {@code @Qualifier}, never left ambiguous.
 *
 * <p>Placement note: {@code br.com.fusionlf.ecm.commons.impl.events} sits under
 * the {@code br.com.fusionlf.ecm} base package scanned by
 * {@code AtlasEcmApplication}, so the bean is picked up without any extra
 * {@code @ComponentScan}. {@code commons/impl} depends only on
 * {@code commons/api} (which declares the port), so this introduces no
 * dependency on any bounded context.
 */
@Component("springDomainEventPublisher")
public class SpringDomainEventPublisher implements DomainEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SpringDomainEventPublisher.class);

    private final ApplicationEventPublisher delegate;

    public SpringDomainEventPublisher(ApplicationEventPublisher delegate) {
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
