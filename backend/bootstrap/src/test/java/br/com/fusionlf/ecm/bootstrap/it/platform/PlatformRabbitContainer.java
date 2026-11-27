package br.com.fusionlf.ecm.bootstrap.it.platform;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;

/** One RabbitMQ container shared by the C-08 outbox ITs. */
final class PlatformRabbitContainer {

    static final GenericContainer<?> CONTAINER = new GenericContainer<>("rabbitmq:3.13-management-alpine")
            .withEnv("RABBITMQ_DEFAULT_USER", "atlas")
            .withEnv("RABBITMQ_DEFAULT_PASS", "atlas-it")
            .withExposedPorts(5672);

    static {
        CONTAINER.start();
    }

    private PlatformRabbitContainer() {
    }

    static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", CONTAINER::getHost);
        registry.add("spring.rabbitmq.port", CONTAINER::getFirstMappedPort);
        registry.add("spring.rabbitmq.username", () -> "atlas");
        registry.add("spring.rabbitmq.password", () -> "atlas-it");
    }
}
