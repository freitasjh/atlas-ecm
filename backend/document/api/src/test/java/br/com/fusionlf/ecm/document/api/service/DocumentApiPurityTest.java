package br.com.fusionlf.ecm.document.api.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentApiPurityTest {

    private static final List<String> FORBIDDEN_IMPORTS = List.of(
            "jakarta.persistence.",
            "org.springframework.amqp.",
            "br.com.fusionlf.ecm.platform.impl.",
            "org.quartz.",
            "redis.clients.",
            "org.apache.solr.");

    private static final List<String> ERROR_CODES = List.of(
            "DOCUMENT_LOCKED",
            "DOCUMENT_LOCK_CONFLICT",
            "DOCUMENT_CHECKIN_COMMENT_REQUIRED",
            "LOCK_MANAGE_REQUIRED",
            "LOCK_HOLDER_REQUIRED");

    @Test
    @DisplayName("document/api stays free of persistence, broker and platform implementation imports")
    void whenApiSourcesScanned_thenNoInfraImport() throws IOException {
        Path apiRoot = backendRoot().resolve("document/api/src/main/java");
        List<String> offenders = new ArrayList<>();
        try (var paths = Files.walk(apiRoot)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(path, StandardCharsets.UTF_8);
                for (String forbidden : FORBIDDEN_IMPORTS) {
                    if (source.contains("import " + forbidden)) {
                        offenders.add(path + " imports " + forbidden);
                    }
                }
            }
        }

        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("C-09 error codes and the lock service port exist in document/api")
    void whenLockContractsDeclared_thenCodesAreStable() throws IOException {
        Path apiRoot = backendRoot().resolve("document/api/src/main/java");
        String sources;
        try (var paths = Files.walk(apiRoot)) {
            sources = paths.filter(p -> p.toString().endsWith(".java"))
                    .map(DocumentApiPurityTest::read)
                    .reduce("", String::concat);
        }

        assertThat(sources).contains("interface DocumentLockService");
        assertThat(sources).contains("checkOut(", "find(", "checkIn(", "discard(", "forceUnlock(");
        assertThat(sources).contains(ERROR_CODES.toArray(String[]::new));
    }

    @Test
    @DisplayName("no new L1 code: PermissionLevel.EDIT is absent from every backend module")
    void whenPermissionLevelsScanned_thenNoEditCode() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (var paths = Files.walk(backendRoot())) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")
                    && p.toString().contains("/src/main/java/")).toList()) {
                if (read(path).contains("PermissionLevel.EDIT")) {
                    offenders.add(path.toString());
                }
            }
        }

        assertThat(offenders).isEmpty();
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
