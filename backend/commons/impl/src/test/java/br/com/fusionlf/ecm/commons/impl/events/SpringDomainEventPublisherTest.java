package br.com.fusionlf.ecm.commons.impl.events;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Consolidated coverage for the single {@link SpringDomainEventPublisher}
 * adapter. It replaces three identical per-bounded-context test classes
 * (organization, metadata, access-control) that asserted the same three
 * behaviors; the payloads here are local test doubles so that
 * {@code commons/impl} keeps depending only on {@code commons/api} and not on
 * any bounded context's events.
 */
class SpringDomainEventPublisherTest {

    record AlphaEvent(String id) {
    }

    record BetaEvent(String id) {
    }

    @Component
    static class CatchAllListener {
        final List<Object> received = new ArrayList<>();

        @EventListener
        public void on(Object event) {
            received.add(event);
        }
    }

    @Component
    static class TypedListener {
        final List<AlphaEvent> received = new ArrayList<>();

        @EventListener
        public void on(AlphaEvent event) {
            received.add(event);
        }
    }

    private AnnotationConfigApplicationContext context(Class<?>... components) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(components);
        context.refresh();
        return context;
    }

    @Test
    @DisplayName("whenPublish_thenEventListenerReceives")
    void whenPublish_thenEventListenerReceives() {
        try (AnnotationConfigApplicationContext context = context(SpringDomainEventPublisher.class,
                CatchAllListener.class)) {
            AlphaEvent event = new AlphaEvent("a-1");

            context.getBean(SpringDomainEventPublisher.class).publish(event);

            assertThat(context.getBean(CatchAllListener.class).received).contains(event);
        }
    }

    @Test
    @DisplayName("whenTwoListeners_thenBothReceiveAndTypedOneFilters")
    void whenTwoListeners_thenBothReceiveAndTypedOneFilters() {
        try (AnnotationConfigApplicationContext context = context(SpringDomainEventPublisher.class,
                CatchAllListener.class, TypedListener.class)) {
            AlphaEvent alpha = new AlphaEvent("a-2");
            BetaEvent beta = new BetaEvent("b-2");

            context.getBean(SpringDomainEventPublisher.class).publish(alpha);
            context.getBean(SpringDomainEventPublisher.class).publish(beta);

            // The catch-all listener also receives Spring's own
            // ContextRefreshedEvent, so assert only on the domain payloads.
            List<Object> payloads = context.getBean(CatchAllListener.class).received.stream()
                    .filter(event -> event instanceof AlphaEvent || event instanceof BetaEvent)
                    .toList();

            assertThat(payloads).containsExactly(alpha, beta);
            assertThat(context.getBean(TypedListener.class).received).containsExactly(alpha);
        }
    }

    @Test
    @DisplayName("whenNoListener_thenNoException")
    void whenNoListener_thenNoException() {
        try (AnnotationConfigApplicationContext context = context(SpringDomainEventPublisher.class)) {
            assertThatCode(() -> context.getBean(SpringDomainEventPublisher.class)
                    .publish(new AlphaEvent("a-3"))).doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("whenNullEvent_thenNoException")
    void whenNullEvent_thenNoException() {
        assertThatCode(() -> new SpringDomainEventPublisher(event -> {
        }).publish(null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("whenNullDelegate_thenThrowNullPointerException")
    void whenNullDelegate_thenThrowNullPointerException() {
        assertThatThrownBy(() -> new SpringDomainEventPublisher(null))
                .isInstanceOf(NullPointerException.class);
    }
}
