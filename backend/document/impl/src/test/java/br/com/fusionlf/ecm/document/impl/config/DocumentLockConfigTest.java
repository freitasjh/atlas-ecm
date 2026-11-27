package br.com.fusionlf.ecm.document.impl.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.PropertyPlaceholderHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentLockConfigTest {

    private static final String KEY = "atlas.document.lock-ttl-minutes";

    @Test
    @DisplayName("default is 480 minutes and ATLAS_DOCUMENT_LOCK_TTL_MINUTES overrides it")
    void whenTtlPropertyResolved_thenDefault480AndEnvOverride60() throws IOException {
        String declared = Files.readAllLines(backendRoot().resolve(
                        "bootstrap/src/main/resources/application.properties"), StandardCharsets.UTF_8)
                .stream()
                .filter(line -> line.startsWith(KEY + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing " + KEY));

        assertThat(declared).isEqualTo(KEY + "=${ATLAS_DOCUMENT_LOCK_TTL_MINUTES:480}");

        PropertyPlaceholderHelper helper = new PropertyPlaceholderHelper("${", "}", ":", '\\', true);
        String value = declared.substring(declared.indexOf('=') + 1);
        assertThat(helper.replacePlaceholders(value, key -> null)).isEqualTo("480");
        assertThat(helper.replacePlaceholders(value,
                new MockEnvironment().withProperty("ATLAS_DOCUMENT_LOCK_TTL_MINUTES", "60")::getProperty))
                .isEqualTo("60");
    }

    @Test
    @DisplayName("the implementation reads the same key with an inline 480 fallback")
    void whenServiceImplScanned_thenValueAnnotationMatches() throws IOException {
        String source = Files.readString(backendRoot().resolve(
                "document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/service/DocumentLockServiceImpl.java"));

        assertThat(source).contains("@Value(\"${atlas.document.lock-ttl-minutes:480}\")");
    }

    private static Path backendRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve("backend/pom.xml"))) {
                return dir.resolve("backend");
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("backend/pom.xml not found");
    }
}
