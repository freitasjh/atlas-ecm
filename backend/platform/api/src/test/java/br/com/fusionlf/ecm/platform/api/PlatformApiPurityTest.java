package br.com.fusionlf.ecm.platform.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformApiPurityTest {

    private static final List<String> FORBIDDEN_IMPORTS = List.of(
            "import org.springframework.",
            "import com.fasterxml.jackson.",
            "import jakarta.persistence.",
            "import com.rabbitmq.",
            "import io.micrometer."
    );

    private static final List<String> FORBIDDEN_DEPENDENCIES = List.of(
            "spring-boot-starter",
            "spring-boot-starter-web",
            "spring-boot-starter-data-jpa",
            "spring-boot-starter-amqp",
            "spring-amqp",
            "jackson-databind",
            "micrometer-core",
            "atlas-ecm-commons-impl"
    );

    @Test
    void whenApiSourcesScanned_thenNoFrameworkImports() throws IOException {
        Path apiRoot = findApiRoot();
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(apiRoot.resolve("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (String line : lines) {
                    for (String forbidden : FORBIDDEN_IMPORTS) {
                        if (line.stripLeading().startsWith(forbidden)) {
                            violations.add(file + ": " + line.strip());
                        }
                    }
                }
            }
        }
        assertThat(violations).as("platform/api must stay pure Java").isEmpty();
    }

    @Test
    void whenApiPomScanned_thenNoFrameworkDependencies() throws IOException {
        String pom = Files.readString(findApiRoot().resolve("pom.xml"), StandardCharsets.UTF_8);
        List<String> violations = FORBIDDEN_DEPENDENCIES.stream()
                .filter(pom::contains)
                .toList();
        assertThat(violations).as("forbidden dependencies in platform/api/pom.xml").isEmpty();
    }

    @Test
    void whenPlatformLayoutChecked_thenWebModuleDoesNotExist() {
        assertThat(Files.isDirectory(findApiRoot().getParent().resolve("web")))
                .as("C-08 has no HTTP surface, so platform/web must not exist")
                .isFalse();
    }

    private static Path findApiRoot() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(here, here.resolve(".."), here.resolve("../.."), here.resolve("../../.."))) {
            Path normalized = candidate.normalize();
            if (Files.isDirectory(normalized.resolve("src/main/java/br/com/fusionlf/ecm/platform/api"))) {
                return normalized;
            }
        }
        throw new IllegalStateException("platform/api root not found from " + here);
    }
}
