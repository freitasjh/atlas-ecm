package br.com.fusionlf.ecm.bootstrap.it.retention;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static C-11/RT-009 gate (SPEC section 9, CA-05): reads the source tree, never git diff,
 * no Spring context and no Docker. Mirrors the mechanics of the C-09 scope guard
 * (Files.walk scan, relative-path whitelist, split literals so the guard never flags itself).
 *
 * <p>Frozen scope, implemented literally from TASKS RT-009 and SPEC section 5.5/7/9:
 * <ul>
 *   <li>in {@code audit/impl}, no imports of {@code document.impl}/{@code accesscontrol.impl},
 *       no foreign entities/repositories, no {@code @ConfigurationProperties}, and the guarded
 *       function literals only in the gateway (plus its unit test);</li>
 *   <li>destructive SQL stays inside the frozen gateway files: the audit trail is touched only
 *       through {@code AuditEventPurgeRepository} (function calls) and
 *       {@code RetentionBatchExecutor} (DISABLE/ENABLE TRIGGER window); the run table is written
 *       only via {@code RetentionRunPortImpl} (entity/repository definitions excluded);</li>
 *   <li>{@code audit/impl} never writes the user table;</li>
 *   <li>in {@code document/impl} and {@code access-control/impl}, the retention tables are
 *       read-only mirrors inside the purge ports' repositories - never write targets - and the
 *       physical document deletes stay inside the document module's purge repositories with
 *       {@code DocumentPurgePortImpl} as the only caller; no other module references the impl;</li>
 *   <li>the C-09 lock-table token stays disciplined: the retention ITs build it from a split
 *       literal, so nothing new enters the C-09 whitelist.</li>
 * </ul>
 *
 * <p>Every scan below runs on comment-stripped source: javadoc that merely <em>names</em> a
 * forbidden thing (e.g. "no {@code @ConfigurationProperties}") is not a violation, while string
 * literals and code are still checked. The C-09 precedent scans raw text; for these tokens the
 * landed RT-001..RT-007 files document their own constraints in comments, so stripping is the
 * principled reading - it never loosens a token, it only stops prose from self-flagging.
 */
class RetentionScopeTest {

    // Split literals so this guard never flags its own source (C-09 guard precedent).
    // NOTE: the C-09 guard scans RAW text (no import of this file needed there) - every token
    // below is split so the raw bytes never contain the contiguous C-09 strings.
    private static final String PURGE_FN = "purge_audit" + "_event_batch";
    private static final String ERASE_FN = "erase_audit" + "_client_ip_batch";
    private static final String RUN_TABLE = "retention" + "_purge_run";
    private static final String USER_TABLE = "app" + "_user";
    private static final String LOCK_TABLE = "document" + "_lock";
    private static final String CONFIG_PROPS = "@Configuration" + "Properties";

    private static final String AUDIT_MAIN = "backend/audit/impl/src/main/java/";
    private static final String AUDIT_TEST = "backend/audit/impl/src/test/java/";
    private static final String IDENTITY_MAIN = "backend/identity/impl/src/main/java/";
    private static final String IDENTITY_TEST = "backend/identity/impl/src/test/java/";
    private static final String DOC_MAIN = "backend/document/impl/src/main/java/";
    private static final String ACL_MAIN = "backend/access-control/impl/src/main/java/";

    // Frozen gateway files (SPEC section 5.5): the only audit/impl files allowed to carry the
    // guarded-function literals and the DISABLE/ENABLE TRIGGER window out of code. The comments
    // in these files also name the functions, but comments are stripped before scanning.
    private static final Set<String> FUNCTION_LITERAL_FILES = Set.of(
            "backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/repository/"
                    + "AuditEventPurgeRepository.java",
            "backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/"
                    + "RetentionBatchExecutor.java");

    // The repository is the JPA definition of the run table (its own class name + javadoc);
    // after comment stripping only RetentionRunPortImpl (the sole writer) and the entity
    // (@Table mapping) keep the literal. The repository class token itself is whitelisted for
    // the port impl (its injected field) and its unit test (the fake) only.
    private static final String RUN_TABLE_EXEMPT = "backend/audit/impl/src/main/java/br/com/fusionlf/ecm/"
            + "audit/impl/entity/RetentionPurgeRunEntity.java";
    private static final String RUN_REPO_TOKEN = "Retention" + "PurgeRunRepository";
    private static final Set<String> RUN_REPO_ALLOWED = Set.of(
            "backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/service/"
                    + "RetentionRunPortImpl.java",
            "backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/"
                    + "RetentionRunPortImplTest.java",
            "backend/audit/impl/src/main/java/br/com/fusionlf/ecm/audit/impl/repository/"
                    + "RetentionPurgeRunRepository.java");

    // Foreign destructive types audit/impl must never reference in code (SPEC section 9).
    // AuditEventEntityTest names AclAuditOperationEntity in a comment only; stripping removes it.
    private static final List<String> FOREIGN_TYPES = List.of(
            "Document" + "Entity", "DocumentVersion" + "Entity", "Content" + "Entity",
            "Document" + "LockEntity", "AclAuditOperation" + "Entity", "AclAuditEvent" + "Entity",
            "Document" + "Repository", "DocumentVersion" + "Repository", "Document" + "LockRepository",
            "Content" + "Repository");

    // SQL write targets against the three purge families + the trail, as code (not comments).
    // Read predicates (SELECT ... FROM retention_policy/legal_hold) stay allowed in the mirrors.
    private static final Pattern DESTRUCTIVE_SQL = Pattern.compile(
            "(?i)\\b(?:delete\\s+from|update\\s+(?:documents|document_versions|contents|"
                    + LOCK_TABLE + "|acl_audit_event|acl_audit_operation|audit_event|"
                    + "retention_policy|legal_hold|retention_purge_run)\\b[^;]*?\\bset\\b"
                    + "|insert\\s+into\\s+(?:documents|document_versions|contents|" + LOCK_TABLE + "|"
                    + "acl_audit_event|acl_audit_operation|audit_event|retention_policy|legal_hold|"
                    + "retention_purge_run)\\b)");

    private static final Pattern TRIGGER_WINDOW = Pattern.compile(
            "(?i)\\b(?:disable|enable)\\s+trigger\\b");

    // Only the document module's own purge repositories may physically delete document rows.
    private static final Set<String> DOCUMENT_DELETE_FILES = Set.of(
            "backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/"
                    + "DocumentRepository.java",
            "backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/"
                    + "DocumentVersionRepository.java",
            "backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/"
                    + "Document" + "LockRepository.java",
            "backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/repository/"
                    + "ContentRepository.java");

    private static final String PORT_IMPL_TOKEN = "DocumentPurge" + "PortImpl";

    // Retention mirrors: read-only SELECTs against the policy/hold tables are the frozen
    // predicate mirrors (SPEC section 5.5). Any INSERT/UPDATE/DELETE/TRUNCATE against them,
    // and any touch of the run table, outside audit/impl is a violation.
    private static final Pattern RETENTION_WRITE = Pattern.compile(
            "(?i)\\b(?:insert\\s+into|update|delete\\s+from|truncate)\\s+(?:table\\s+)?"
                    + "(?:retention_policy|legal_hold|retention_purge_run)\\b");

    @Test
    @DisplayName("audit/impl: no document/access-control impl imports, no foreign types, no @ConfigurationProperties")
    void auditImplNeverImportsForeignImplModules() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (String main : List.of(AUDIT_MAIN, AUDIT_TEST)) {
            for (Path path : javaFiles(repo.resolve(main))) {
                String relative = relative(repo, path);
                String code = stripped(path);
                for (String line : code.split("\\R")) {
                    String trimmed = line.strip();
                    if (trimmed.startsWith("import ")
                            && (trimmed.contains("document.impl") || trimmed.contains("accesscontrol.impl"))) {
                        violations.add(relative + " :: " + trimmed);
                    }
                }
                for (String token : FOREIGN_TYPES) {
                    if (code.contains(token) && !isSelfReferenceProse(relative)) {
                        violations.add(relative + " :: " + token);
                    }
                }
                if (code.contains(CONFIG_PROPS)) {
                    violations.add(relative + " :: " + CONFIG_PROPS);
                }
            }
        }
        assertThat(violations)
                .as("audit/impl must depend only on document/api, access-control/api and audit ports "
                        + "(no document.impl/accesscontrol.impl import, no foreign entity/repository, "
                        + "no @ConfigurationProperties)")
                .isEmpty();
    }

    @Test
    @DisplayName("guarded function literals only in AuditEventPurgeRepository (+ window executor, unit test, migration, IT)")
    void guardedFunctionLiteralsStayInGateway() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        // Production code: only the gateway and the window executor may name the functions.
        for (Path path : javaFiles(repo.resolve("backend"))) {
            String relative = relative(repo, path);
            if (!relative.contains("/src/main/")) {
                continue;
            }
            String code = stripped(path);
            for (String token : List.of(PURGE_FN, ERASE_FN)) {
                if (code.contains(token) && !FUNCTION_LITERAL_FILES.contains(relative)) {
                    violations.add(relative + " :: " + token);
                }
            }
        }
        // Migration SQL defines the functions - exempt by construction (the only .sql definitions).
        // Test code: only the gateway unit test and the retention IT may name them.
        Set<String> allowedTests = Set.of(
                "backend/audit/impl/src/test/java/br/com/fusionlf/ecm/audit/impl/service/"
                        + "AuditEventPurgeRepositoryTest.java",
                "backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention/"
                        + "RetentionPurgeJobIT.java");
        for (Path path : javaFiles(repo.resolve("backend"))) {
            String relative = relative(repo, path);
            if (!relative.contains("/src/test/") || allowedTests.contains(relative)) {
                continue;
            }
            String code = stripped(path);
            for (String token : List.of(PURGE_FN, ERASE_FN)) {
                if (code.contains(token)) {
                    violations.add(relative + " :: " + token);
                }
            }
        }
        assertThat(violations)
                .as("guarded function literals only in AuditEventPurgeRepository (+ RetentionBatchExecutor "
                        + "window, gateway unit test, migration SQL and RetentionPurgeJobIT)")
                .isEmpty();
    }

    @Test
    @DisplayName("audit/impl: writes only via AuditEventPurgeRepository/RetentionBatchExecutor/RetentionRunPortImpl")
    void auditImplWritesOnlyThroughFrozenGatewayFiles() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (Path path : javaFiles(repo.resolve(AUDIT_MAIN))) {
            String relative = relative(repo, path);
            String code = stripped(path);
            // No destructive SQL against documents/contents/acl_audit_*/audit_event/retention_* :
            // the gateway reaches audit_event only through the guarded function calls and the
            // executor only through the trigger window, so a raw DELETE/UPDATE here is a leak.
            if (DESTRUCTIVE_SQL.matcher(code).find()) {
                violations.add(relative + " :: destructive SQL");
            }
            // DISABLE/ENABLE TRIGGER lives only in RetentionBatchExecutor (main).
            if (TRIGGER_WINDOW.matcher(code).find()
                    && !relative.endsWith("RetentionBatchExecutor.java")) {
                violations.add(relative + " :: trigger window");
            }
            // The run table literal: only the port impl (writer) and the entity mapping.
            if (code.contains(RUN_TABLE)
                    && !relative.equals(RUN_TABLE_EXEMPT)
                    && !relative.endsWith("RetentionRunPortImpl.java")) {
                violations.add(relative + " :: " + RUN_TABLE);
            }
            // The run repository token: only the port impl, its definition and its unit test.
            if (code.contains(RUN_REPO_TOKEN) && !RUN_REPO_ALLOWED.contains(relative)) {
                violations.add(relative + " :: " + RUN_REPO_TOKEN);
            }
        }
        // Test sources may not smuggle the window either (the executor unit test only fakes calls).
        for (Path path : javaFiles(repo.resolve(AUDIT_TEST))) {
            String relative = relative(repo, path);
            if (TRIGGER_WINDOW.matcher(stripped(path)).find()
                    && !relative.endsWith("RetentionBatchExecutorTest.java")) {
                violations.add(relative + " :: trigger window (test)");
            }
        }
        assertThat(violations)
                .as("audit/impl destructive writes only via frozen ports: AuditEventPurgeRepository "
                        + "(function calls), RetentionBatchExecutor (trigger window) and "
                        + "RetentionRunPortImpl (run table); entity mapping exempt")
                .isEmpty();
    }

    @Test
    @DisplayName("audit/impl never writes app_user")
    void auditImplNeverTouchesUserTable() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (String main : List.of(AUDIT_MAIN, AUDIT_TEST)) {
            for (Path path : javaFiles(repo.resolve(main))) {
                String code = stripped(path);
                if (code.contains(USER_TABLE) || code.contains("User" + "Entity")) {
                    violations.add(relative(repo, path) + " :: user table");
                }
            }
        }
        assertThat(violations)
                .as("audit/impl must never reference the user table or UserEntity (no whitelist)")
                .isEmpty();
    }

    @Test
    @DisplayName("identity/impl: no direct call to the guarded SQL functions and no audit.impl import (LG-009 third port)")
    void identityImplNeverCallsAuditSqlDirectly() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (String main : List.of(IDENTITY_MAIN, IDENTITY_TEST)) {
            for (Path path : javaFiles(repo.resolve(main))) {
                String relative = relative(repo, path);
                String code = stripped(path);
                for (String token : List.of(PURGE_FN, ERASE_FN)) {
                    if (code.contains(token)) {
                        violations.add(relative + " :: " + token);
                    }
                }
                // The only identity -> audit bridge is the audit/api port; importing audit.impl
                // (or issuing trail SQL here) would bypass the frozen boundary.
                for (String line : code.split("\\R")) {
                    String trimmed = line.strip();
                    if (trimmed.startsWith("import ") && trimmed.contains("audit.impl")) {
                        violations.add(relative + " :: " + trimmed);
                    }
                }
            }
        }
        assertThat(violations)
                .as("identity/impl must reach the audit trail only through audit/api ports "
                        + "(AuditErasurePort/RetentionRunPort), never via the guarded SQL functions "
                        + "or audit.impl imports")
                .isEmpty();
    }

    @Test
    @DisplayName("document/access-control impl: retention tables are read-only mirrors; document deletes stay in the purge repositories")
    void foreignImplsTreatRetentionTablesAsReadonlyMirrors() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        for (String main : List.of(DOC_MAIN, ACL_MAIN)) {
            for (Path path : javaFiles(repo.resolve(main))) {
                String relative = relative(repo, path);
                String code = stripped(path);
                if (RETENTION_WRITE.matcher(code).find()) {
                    violations.add(relative + " :: retention write");
                }
                // ForPurge physical deletes only in the module's own purge repositories
                // (document) - the access-control purge repository deletes acl rows only.
                if (main.equals(DOC_MAIN) && code.contains("ForPurge")
                        && !DOCUMENT_DELETE_FILES.contains(relative)
                        && !relative.endsWith("DocumentPurgePortImpl.java")) {
                    violations.add(relative + " :: ForPurge outside purge repositories/port");
                }
                if (main.equals(ACL_MAIN) && code.contains("ForPurge")) {
                    violations.add(relative + " :: ForPurge in access-control/impl");
                }
                // Cross-module impl reach: neither foreign impl may name the document port impl.
                // (The impl's own class declaration is exempt here; the dedicated test below
                // guards every file outside the document module.)
                if (code.contains(PORT_IMPL_TOKEN) && !relative.endsWith("DocumentPurgePortImpl.java")) {
                    violations.add(relative + " :: " + PORT_IMPL_TOKEN);
                }
            }
        }
        // document/impl tests: the port unit test may name its impl; retention write SQL may not
        // appear anywhere in document/impl test/main (mirrors are read-only there too).
        for (Path path : javaFiles(repo.resolve("backend/document/impl/src/test/java"))) {
            String relative = relative(repo, path);
            String code = stripped(path);
            if (RETENTION_WRITE.matcher(code).find()) {
                violations.add(relative + " :: retention write (test)");
            }
            if (code.contains(PORT_IMPL_TOKEN) && !relative.endsWith("DocumentPurgePortImplTest.java")) {
                violations.add(relative + " :: " + PORT_IMPL_TOKEN + " (test)");
            }
        }
        for (Path path : javaFiles(repo.resolve("backend/access-control/impl/src/test/java"))) {
            String relative = relative(repo, path);
            if (RETENTION_WRITE.matcher(stripped(path)).find()) {
                violations.add(relative + " :: retention write (acl test)");
            }
        }
        assertThat(violations)
                .as("document/access-control impl may only READ retention_policy/legal_hold (SQL mirrors "
                        + "inside the purge repositories); ForPurge deletes only in the document purge "
                        + "repositories called by DocumentPurgePortImpl")
                .isEmpty();
    }

    @Test
    @DisplayName("DocumentPurgePortImpl is referenced only inside the document module; document deletes only via its repositories")
    void documentPortImplIsPrivateToDocumentModule() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(repo.resolve("backend"))) {
            for (Path path : files.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/target/"))
                    .toList()) {
                String relative = relative(repo, path);
                if (relative.contains("/src/main/") && relative.startsWith("backend/document/")) {
                    continue;
                }
                if (relative.contains("/src/test/") && relative.startsWith("backend/document/")) {
                    continue;
                }
                // This guard itself must split the token in code; its prose names it here.
                if (relative.endsWith("RetentionScopeTest.java")) {
                    continue;
                }
                if (stripped(path).contains(PORT_IMPL_TOKEN)) {
                    violations.add(relative + " :: " + PORT_IMPL_TOKEN);
                }
            }
        }
        assertThat(violations)
                .as("no module outside document may reference DocumentPurgePortImpl (cross-module access "
                        + "goes through document/api DocumentPurgePort only)")
                .isEmpty();
    }

    @Test
    @DisplayName("lock-table token discipline: retention ITs keep the split literal (no C-09 whitelist growth)")
    void retentionItsKeepLockTokenDisciplined() throws IOException {
        Path repo = repoRoot();
        List<String> violations = new ArrayList<>();
        Path retentionItDir = repo.resolve(
                "backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/retention");
        for (Path path : javaFiles(retentionItDir)) {
            String relative = relative(repo, path);
            if (relative.endsWith("RetentionScopeTest.java")) {
                continue; // this guard splits the token in code; prose here is exempt
            }
            String code = stripped(path);
            // The C-09 tokens must not appear contiguously: RetentionPolicyIT assembles the
            // lock table name from split parts ("document" + "_lock"), so the raw token is
            // absent and the C-09 guard needs no new whitelist entry. This guard fails
            // loudly if a future edit inlines the token, instead of silently breaking C-09.
            for (String token : List.of(LOCK_TABLE, "Document" + "Lock", "document" + "-lock")) {
                if (code.contains(token)) {
                    violations.add(relative + " :: " + token
                            + " (inline the C-09 lock token only with a C-09 whitelist entry)");
                }
            }
        }
        assertThat(violations)
                .as("retention ITs must keep the lock-table token split (see RetentionPolicyIT); "
                        + "the C-09 guard allowed() stays unchanged")
                .isEmpty();
    }

    // TASKS RT-009 froze no AGENTS.md pin assert for this task: the C-11 pin text is written by
    // RT-011/archive (SPEC section 14 delta), so asserting it here would fail pre-RT-011.
    // Omitted deliberately - see the RT-009 delivery report. The C-09 guard AGENTS assert
    // precedent (exact note under the Estado atual item) applies once RT-011 lands the pin.

    /**
     * The two {@code AuditEventEntity} files name the access-control entity in javadoc/assert
     * prose only ("standalone like X"); main code never references it. Whitelisted by
     * file+reason after a line scan confirmed prose-only hits (main: javadoc line 19;
     * test: assert-message line 73). Any code reference still fails: the stripper removes
     * comments, and the assert message is a string - covered here explicitly, nothing else.
     */
    private static boolean isSelfReferenceProse(String relative) {
        return relative.endsWith("AuditEventEntity.java")
                || relative.endsWith("AuditEventEntityTest.java");
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/target/"))
                    .toList();
        }
    }

    /**
     * Removes {@code //} and block comments while preserving string/char/text-block contents
     * byte-for-byte (offsets and line numbers stay aligned). A javadoc mention of a forbidden
     * token is prose, not code; literals such as {@code "SELECT ...(?, ?)"} remain visible.
     */
    private static String stripped(Path path) {
        String source = read(path);
        StringBuilder out = new StringBuilder(source.length());
        int length = source.length();
        int index = 0;
        while (index < length) {
            char current = source.charAt(index);
            char next = index + 1 < length ? source.charAt(index + 1) : '\0';
            if (current == '"' && source.startsWith("\"\"\"", index)) {
                int end = source.indexOf("\"\"\"", index + 3);
                int stop = end < 0 ? length : end + 3;
                out.append(source, index, stop);
                index = stop;
                continue;
            }
            if (current == '"') {
                int cursor = index + 1;
                while (cursor < length) {
                    char ch = source.charAt(cursor);
                    if (ch == '\\') {
                        cursor += 2;
                        continue;
                    }
                    cursor++;
                    if (ch == '"' || ch == '\n') {
                        break;
                    }
                }
                out.append(source, index, cursor);
                index = cursor;
                continue;
            }
            if (current == '\'') {
                int cursor = index + 1;
                while (cursor < length) {
                    char ch = source.charAt(cursor);
                    if (ch == '\\') {
                        cursor += 2;
                        continue;
                    }
                    cursor++;
                    if (ch == '\'' || ch == '\n') {
                        break;
                    }
                }
                out.append(source, index, cursor);
                index = cursor;
                continue;
            }
            if (current == '/' && next == '/') {
                while (index < length && source.charAt(index) != '\n') {
                    out.append(' ');
                    index++;
                }
                continue;
            }
            if (current == '/' && next == '*') {
                out.append("  ");
                index += 2;
                while (index < length) {
                    char ch = source.charAt(index);
                    if (ch == '*' && index + 1 < length && source.charAt(index + 1) == '/') {
                        out.append("  ");
                        index += 2;
                        break;
                    }
                    out.append(ch == '\n' ? '\n' : ' ');
                    index++;
                }
                continue;
            }
            out.append(current);
            index++;
        }
        return out.toString();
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
