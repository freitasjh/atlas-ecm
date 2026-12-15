package br.com.fusionlf.ecm.bootstrap.it.document;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Static C-09 gate: reads the source tree, never git diff, no Spring context and no Docker. */
class DocumentLockScopeTest {

    private static final List<String> NOTE = List.of(
            "C-09 adiciona document_lock em db/migration/document",
            "(V20261216001), agregado separado de documents; guard de lock centralizado no",
            "DocumentVersionServiceImpl bloqueia todas as criacoes de versao com lock ativo; check-in",
            "cria versao e remove lock na mesma transacao; force-unlock exige MANAGE e auditoria via",
            "outbox (quatro eventos com aggregateType DOCUMENT); TTL padrao 480 min configuravel por",
            "atlas.document.lock-ttl-minutes; DocumentLockIT vive em bootstrap/src/test/java/**",
            "/it/document/ e roda no Failsafe dentro de mvn clean install. PermissionLevel.WRITE,",
            "nunca EDIT.");

    private static final List<String> C09_TOKENS = List.of("DocumentLock", "document_lock", "document-lock",
            "atlas.document.lock-ttl-minutes", "DOCUMENT_CHECKIN_COMMENT_REQUIRED", "DOCUMENT_LOCK_CONFLICT",
            "DocumentCheckedOut", "DocumentCheckedIn", "DocumentLockDiscarded", "DocumentLockForceReleased",
            "V20261216001");

    private static final Set<String> SUFFIXES = Set.of(".java", ".xml", ".sql", ".properties",
            ".yml", ".yaml", ".ts", ".vue", ".js");

    private static final Pattern DOCUMENTS_LOCK_DDL = Pattern.compile("(?is)"
            + "(?:ALTER\\s+TABLE\\s+(?:ONLY\\s+)?documents|CREATE\\s+TABLE\\s+"
            + "(?:IF\\s+NOT\\s+EXISTS\\s+)?documents)\\b[\\s\\S]*?\\block\\b");

    // C-10 COV-009 (R3, ADR-002 section 3.5): the document module may USE the audit port
    // (audit/api) but must never own audit_event DDL/entity. Split literals so this guard
    // does not flag its own source; the table literal matches DDL/entity markers only.
    private static final String AUDIT_TABLE = "audit" + "_event";
    private static final Pattern AUDIT_OWNERSHIP = Pattern.compile(
            "(?i)(?:create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?" + AUDIT_TABLE
                    + "\\b|alter\\s+table\\s+(?:only\\s+)?" + AUDIT_TABLE + "\\b"
                    + "|@table\\s*\\([^)]*" + AUDIT_TABLE + "|name\\s*=\\s*\"" + AUDIT_TABLE + "\")");

    @Test
    @DisplayName("C-09 artifacts stay inside the approved source paths")
    void c09SourcesStayInsideWhitelist() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (Path root : List.of(repo.resolve("backend"), repo.resolve("frontend/src"), repo.resolve("docker"))) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(root)) {
                for (Path path : files.filter(Files::isRegularFile).filter(DocumentLockScopeTest::scanned).toList()) {
                    String relative = relative(repo, path);
                    boolean allowed = allowed(repo, path);
                    if (!allowed && artifactName(path)) {
                        violations.add(relative + " :: path");
                    }
                    if (allowed) {
                        continue;
                    }
                    String content = read(path);
                    for (String token : C09_TOKENS) {
                        if (content.contains(token)) {
                            violations.add(relative + " :: " + token);
                        }
                    }
                }
            }
        }
        assertThat(violations)
                .as("C-09 outside document/{api,impl,dbupdate,web/internal}, application.properties, "
                        + "C-09 tests and the approved AGENTS.md note")
                .isEmpty();
    }

    @Test
    @DisplayName("no Rabbit listener, Quartz starter or own audit table entered C-09; audit port allowed")
    void noBrokersSchedulersOrAuditTable() throws IOException {
        Path repo = repoRoot();
        Path backend = repo.resolve("backend");
        // Split literals so this guard does not flag its own source.
        String annotation = "@Rabbit" + "Listener";
        String starter = "spring-boot-starter-" + "quartz";

        try (Stream<Path> files = Files.walk(backend)) {
            List<String> hits = files.filter(Files::isRegularFile).filter(DocumentLockScopeTest::scanned).toList()
                    .stream().filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> read(path).contains(annotation))
                    .map(path -> relative(repo, path) + " :: " + annotation).toList();
            assertThat(hits).as("no RabbitListener in C-09").isEmpty();
        }

        List<Path> poms;
        try (Stream<Path> files = Files.walk(backend)) {
            poms = files.filter(path -> path.getFileName().toString().equals("pom.xml")).toList();
        }
        assertThat(poms.stream().filter(path -> read(path).contains(starter))
                .map(path -> relative(repo, path) + " :: " + starter).toList())
                .as("no Quartz starter").isEmpty();

        try (Stream<Path> files = Files.walk(backend.resolve("document"))) {
            assertThat(files.filter(Files::isRegularFile).filter(DocumentLockScopeTest::scanned)
                    // COV-009: port usage (AuditRecorder/AuditEventDraft/AuditAction imports and
                    // record calls) is allowed; own DDL/entity/repository of the audit table is not.
                    .filter(path -> AUDIT_OWNERSHIP.matcher(read(path)).find())
                    .map(path -> relative(repo, path) + " :: own audit table").toList())
                    .as("own audit_event DDL/entity under backend/document").isEmpty();
        }
    }

    @Test
    @DisplayName("documents gains no lock column and only the approved migration creates document_lock")
    void documentsHaveNoLockColumn() throws IOException {
        Path backend = repoRoot().resolve("backend");
        Path entity = backend.resolve("document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/entity/"
                + "DocumentEntity.java");
        assertThat(read(entity)).as("DocumentEntity.java :: lock column").doesNotContainPattern("(?i)lock");

        Path migrations = backend.resolve("document/dbupdate/src/main/resources/db/migration/document");
        Path approved = migrations.resolve("V20261216001__create_document_lock.sql");
        String approvedSql = read(approved);
        assertThat(approvedSql).contains("CREATE TABLE IF NOT EXISTS document_lock")
                .doesNotContainPattern("(?is)ALTER\\s+TABLE\\s+(?:ONLY\\s+)?documents");

        try (Stream<Path> files = Files.walk(migrations)) {
            List<String> violations = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".sql") && !path.equals(approved))
                    .filter(path -> DOCUMENTS_LOCK_DDL.matcher(read(path)).find())
                    .map(path -> path.getFileName() + " :: lock column in documents").toList();
            assertThat(violations).as("no lock column in documents migrations").isEmpty();
        }
    }

    @Test
    @DisplayName("AGENTS.md carries only the approved C-09 note on the Estado atual item")
    void agentsNoteIsExact() throws IOException {
        Path agents = repoRoot().resolve("AGENTS.md");
        List<String> lines = read(agents).lines().toList();
        int stateAt = IntStream.range(0, lines.size())
                .filter(index -> lines.get(index).startsWith("- **Estado atual:**"))
                .findFirst().orElseThrow(() -> new AssertionError("AGENTS.md :: Estado atual item missing"));
        assertThat(lines.subList(stateAt + 1, Math.min(lines.size(), stateAt + 1 + NOTE.size())))
                .as("AGENTS.md :: approved C-09 note").containsExactlyElementsOf(NOTE);
        assertThat(lines.stream().filter(line -> line.startsWith(NOTE.get(0))).count())
                .as("AGENTS.md :: duplicate C-09 note").isOne();
        // shortcut: without git the baseline is unavailable, so out-of-scope detection covers C-09 source markers only.
    }

    private static boolean allowed(Path repo, Path path) {
        String relative = relative(repo, path);
        if (relative.startsWith("backend/document/api/") || relative.startsWith("backend/document/impl/")
                || relative.startsWith("backend/document/dbupdate/")
                || relative.startsWith("backend/document/web/internal/")
                || relative.equals("backend/bootstrap/src/main/resources/application.properties")) {
            return true;
        }
        String name = path.getFileName().toString();
        // Migration-pin tests legitimately touched by C-09 to expect the new migration.
        boolean migrationPin = Set.of("AclSnapshotConsistencyIT.java", "OnPremSmokeIT.java",
                "OnPremPackageContractTest.java", "VersionKindIT.java").contains(name);
        // COV-009 (pre-existing C-10 naming collision): the audit catalog names its family after
        // the lock controller in a comment; naming the controller is not a C-09 artifact.
        boolean auditCatalog = relative.startsWith("backend/audit/api/")
                && (name.equals("AuditAction.java") || name.equals("AuditActionTest.java"));
        return relative.startsWith("backend/") && relative.contains("/src/test/")
                && (name.startsWith("DocumentLock") || name.equals("SchemaAlignmentTest.java") || migrationPin)
                || auditCatalog;
    }

    private static boolean artifactName(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.contains("documentlock") || name.contains("document_lock") || name.contains("document-lock")
                || name.contains("v20261216001");
    }

    private static boolean scanned(Path path) {
        String text = path.toString();
        if (text.contains("/target/") || text.contains("/node_modules/") || text.contains("/.git/")
                || text.contains("/.spec/") || text.contains("/.idea/")
                || text.endsWith(".flattened-pom.xml")) {
            return false;
        }
        return SUFFIXES.stream().anyMatch(text::endsWith);
    }

    private static String relative(Path repo, Path path) {
        return repo.relativize(path).toString().replace('\\', '/');
    }

    private static Path repoRoot() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate = here; candidate != null; candidate = candidate.getParent()) {
            if (Files.isRegularFile(candidate.resolve("AGENTS.md"))
                    && Files.isRegularFile(candidate.resolve("backend/pom.xml"))) {
                return candidate;
            }
        }
        throw new IllegalStateException("repository root not found from " + here);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
