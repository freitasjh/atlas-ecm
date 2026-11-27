package br.com.fusionlf.ecm.bootstrap.it.platform;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Static scope gate for C-08: no git diff inspection, no Spring context, no Docker. */
class PlatformOutboxScopeTest {

    @Test
    void platformHasNoWebModuleAndNoRestController() throws IOException {
        Path backend = backendRoot();

        assertThat(Files.exists(backend.resolve("platform/web")))
                .as("platform/web must not exist in C-08").isFalse();
        try (Stream<Path> sources = sources(backend.resolve("platform"))) {
            assertThat(sources.filter(path -> read(path).contains("@RestController")).map(Path::toString))
                    .isEmpty();
        }
    }

    @Test
    void noRabbitListenerExists() throws IOException {
        // Split literal so the guard does not flag its own source file.
        String annotation = "@Rabbit" + "Listener";
        try (Stream<Path> sources = sources(backendRoot())) {
            assertThat(sources.filter(path -> read(path).contains(annotation)).map(Path::toString))
                    .isEmpty();
        }
    }

    @Test
    void noPomDeclaresQuartz() throws IOException {
        Path backend = backendRoot();
        List<Path> poms;
        try (Stream<Path> found = Files.walk(backend)) {
            poms = found.filter(path -> path.getFileName().toString().equals("pom.xml")).toList();
        }
        assertThat(poms).isNotEmpty();
        assertThat(poms.stream().filter(path -> read(path).toLowerCase().contains("quartz")).map(Path::toString))
                .isEmpty();
    }

    @Test
    void existingSyncListenersStillRequireTheProducerTransaction() throws IOException {
        Path backend = backendRoot();

        assertThat(sourceNamed(backend, "TenantAdminRootGrantListener.java"))
                .contains("@Transactional(propagation = Propagation.MANDATORY)");
        assertThat(sourceNamed(backend, "TenantMembershipActivatedPersonalFolderListener.java"))
                .contains("@Transactional(propagation = Propagation.MANDATORY)");
    }

    private static Path backendRoot() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(here, here.getParent(), here.resolve("backend"),
                here.getParent().resolve("backend"))) {
            if (candidate != null && Files.isDirectory(candidate.resolve("platform"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("backend root not found from " + here);
    }

    private static Stream<Path> sources(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return Stream.empty();
        }
        return Files.walk(root).filter(path -> path.toString().contains("/src/")
                && path.getFileName().toString().endsWith(".java"));
    }

    private static String sourceNamed(Path root, String name) throws IOException {
        try (Stream<Path> sources = sources(root)) {
            Path found = sources.filter(path -> path.getFileName().toString().equals(name))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("source not found: " + name));
            return read(found);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
