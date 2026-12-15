package br.com.fusionlf.ecm.platform.impl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformConfigTest {

    private static final List<String> REQUIRED_KEYS = List.of(
            "atlas.outbox.enabled",
            "atlas.outbox.poll-interval-ms",
            "atlas.outbox.batch-size",
            "atlas.outbox.max-attempts",
            "atlas.outbox.dlq-retry-delay-ms",
            "spring.rabbitmq.host",
            "spring.rabbitmq.port",
            "spring.rabbitmq.username",
            "spring.rabbitmq.password",
            "spring.rabbitmq.virtual-host",
            "spring.rabbitmq.publisher-confirm-type",
            "spring.rabbitmq.publisher-returns"
    );

    @Test
    void whenPropertiesLoaded_thenOutboxAndRabbitKeysArePresent() throws IOException {
        Map<String, String> properties = loadProperties();

        assertThat(properties).containsKeys(REQUIRED_KEYS.toArray(String[]::new));
        assertThat(properties).containsEntry("atlas.outbox.enabled", "${ATLAS_OUTBOX_ENABLED:true}");
        assertThat(properties).containsEntry("atlas.outbox.poll-interval-ms", "${ATLAS_OUTBOX_POLL_INTERVAL_MS:5000}");
        assertThat(properties).containsEntry("atlas.outbox.batch-size", "${ATLAS_OUTBOX_BATCH_SIZE:50}");
        assertThat(properties).containsEntry("atlas.outbox.max-attempts", "${ATLAS_OUTBOX_MAX_ATTEMPTS:5}");
        assertThat(properties).containsEntry("atlas.outbox.dlq-retry-delay-ms", "${ATLAS_OUTBOX_DLQ_RETRY_DELAY_MS:3600000}");
        assertThat(properties).containsEntry("spring.rabbitmq.publisher-confirm-type", "correlated");
        assertThat(properties).containsEntry("spring.rabbitmq.publisher-returns", "true");
    }

    @Test
    void whenFlywayLocationsRead_thenAuditLocationIsLast() throws IOException {
        String locations = loadProperties().get("spring.flyway.locations");
        assertThat(locations).isNotNull()
                .endsWith("classpath:db/migration/platform,classpath:db/migration/audit");
    }

    @Test
    void whenEnvironmentOverridesBatchSize_thenResolvedValueIsTen() throws IOException {
        String configured = loadProperties().get("atlas.outbox.batch-size");
        assertThat(configured).isEqualTo("${ATLAS_OUTBOX_BATCH_SIZE:50}");

        assertThat(resolve(configured, Map.of("ATLAS_OUTBOX_BATCH_SIZE", "10"))).isEqualTo("10");
        assertThat(resolve(configured, Map.of())).isEqualTo("50");
    }

    @Test
    void whenCredentialsConfigured_thenTheyComeOnlyFromEnvironment() throws IOException {
        Map<String, String> properties = loadProperties();
        assertThat(properties.get("spring.rabbitmq.username")).startsWith("${RABBITMQ_USERNAME:");
        assertThat(properties.get("spring.rabbitmq.password")).startsWith("${RABBITMQ_PASSWORD:");
        assertThat(properties.get("spring.rabbitmq.password")).doesNotContain("secret", "token");
    }

    private static String resolve(String value, Map<String, String> env) {
        if (value == null || !value.startsWith("${") || !value.endsWith("}")) {
            return value;
        }
        String body = value.substring(2, value.length() - 1);
        int colon = body.indexOf(':');
        String key = colon < 0 ? body : body.substring(0, colon);
        String fallback = colon < 0 ? "" : body.substring(colon + 1);
        return env.getOrDefault(key, fallback);
    }

    private static Map<String, String> loadProperties() throws IOException {
        Path properties = findApplicationProperties();
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : Files.readAllLines(properties, StandardCharsets.UTF_8)) {
            String stripped = line.strip();
            if (stripped.isEmpty() || stripped.startsWith("#")) {
                continue;
            }
            int separator = stripped.indexOf('=');
            if (separator > 0) {
                values.put(stripped.substring(0, separator).strip(), stripped.substring(separator + 1).strip());
            }
        }
        return values;
    }

    private static Path findApplicationProperties() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(
                here.resolve("bootstrap/src/main/resources/application.properties"),
                here.resolve("../bootstrap/src/main/resources/application.properties"),
                here.resolve("../../bootstrap/src/main/resources/application.properties"),
                here.resolve("../backend/bootstrap/src/main/resources/application.properties"))) {
            Path normalized = candidate.normalize();
            if (Files.isRegularFile(normalized)) {
                return normalized;
            }
        }
        throw new IllegalStateException("application.properties not found from " + here);
    }
}
