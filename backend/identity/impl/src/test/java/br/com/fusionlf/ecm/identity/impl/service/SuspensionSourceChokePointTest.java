package br.com.fusionlf.ecm.identity.impl.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SPEC B (C-3 / R2 / N3) — every write that produces {@code SUSPENDED} on a {@code company_user}
 * passes through the single choke point {@link CompanyUserSuspension}, or the build fails.
 *
 * <h2>Why a test and not a one-time search</h2>
 * <p>The dev verified the choke point once by searching the tree by hand. A hand search is a check
 * nobody re-runs: the next {@code setStatus(SUSPENDED)} added anywhere in {@code src/main/java}
 * sails through, fabricates provenance the database was never asked about, and the class of defect
 * this cycle exists to eliminate comes back green. A rule that is not in the gate is not a rule. So
 * the check lives here, in Surefire, on every {@code mvn test} and {@code mvn clean install}.</p>
 *
 * <h2>The scan root</h2>
 * <p>{@code backend/**&#47;src/main/java} — the whole backend, not one module. A second writer in
 * another bounded context is exactly the regression this exists for; scanning only
 * {@code identity/impl} would miss it. The root is resolved by walking up from the Surefire working
 * directory to the backend reactor; if it is not found the test fails instead of passing on an
 * empty tree (a green light wired to nothing is the shape this cycle already paid for).</p>
 *
 * <h2>What counts as a writer</h2>
 * <p>{@code setStatus(CompanyUserStatus.SUSPENDED)} (or the short {@code setStatus(SUSPENDED)}), the
 * only shape the code uses, plus raw DML that names {@code company_user} and {@code 'SUSPENDED'} in
 * the same method — the two ways a suspension can be written without passing through the choke
 * point.</p>
 *
 * <h2>Self-test (C-3)</h2>
 * <p>The test does not ask to be believed. It runs the very same scanner against a synthetic source
 * tree containing an illicit writer outside {@code CompanyUserSuspension} and asserts the scanner
 * flags it and that the build-check (the {@code ungoverned} computation) would be RED. During the
 * C-2/C-3 development the same was done against the real tree by injecting a probe method (see
 * {@code harness/} — the run that failed is kept). An allowlist and a scanner that can never fail
 * are indistinguishable from no check at all.</p>
 */
class SuspensionSourceChokePointTest {

    /** The whole backend's main sources, per SPEC B: a second writer can live in any context. */
    private static final Path BACKEND_MAIN_ROOT = resolveBackendRoot();

    /**
     * The writers of a {@code SUSPENDED} membership that are allowed, and the reason each is safe.
     * There is exactly one today — the choke point itself — and the reason has to name the property
     * that makes it the intended single writer.
     */
    private static final Map<String, String> ALLOWLIST = buildAllowlist();

    private static Map<String, String> buildAllowlist() {
        Map<String, String> allowed = new LinkedHashMap<>();
        allowed.put("CompanyUserSuspension#applyGlobalBlock",
                "THE choke point. It is the only place allowed to write SUSPENDED, and it writes the "
                        + "provenance in the same statement: only an effective ACTIVE -> SUSPENDED transition "
                        + "writes GLOBAL_BLOCK, and anything else returns false without touching the row, so it "
                        + "cannot fabricate provenance for a row it did not transition (SPEC B, D4). A second "
                        + "writer is a defect, not a variant, and must be routed through here rather than added "
                        + "to this list.");
        return allowed;
    }

    // ------------------------------------------------------------------ the rule

    @Test
    @DisplayName("C-3: every SUSPENDED writer in backend/**/src/main/java reaches the choke point or is justified")
    void whenEverySuspensionWriterIsAudited_thenAllAreGovernedOrJustified() {
        Set<String> writers = detectWriters(BACKEND_MAIN_ROOT);

        assertThat(writers)
                .as("the scan must SEE the choke point — an empty result means the scanner is broken, "
                        + "not that the backend is clean")
                .isNotEmpty()
                .contains("CompanyUserSuspension#applyGlobalBlock");

        assertThat(ungoverned(writers))
                .as("writers of SUSPENDED that do not pass through CompanyUserSuspension and are not on "
                        + "the allowlist with a written reason. Route the write through the choke point, or — "
                        + "if it genuinely cannot — add it to ALLOWLIST with the reason it is safe.")
                .isEmpty();
    }

    @Test
    @DisplayName("C-3: no allowlist entry is a bare name, and none of them is stale")
    void whenTheAllowlistIsAudited_thenEveryEntryIsJustifiedAndLive() {
        final int minimumJustificationLength = 120;
        ALLOWLIST.forEach((writer, reason) -> {
            assertThat(reason)
                    .as("allowlist entry '%s' must carry the reason it is safe", writer)
                    .isNotBlank();
            assertThat(reason.strip().length())
                    .as("allowlist entry '%s' carries %d chars; a real justification names the "
                                    + "property that makes this writer the intended one and clears %d",
                            writer, reason.strip().length(), minimumJustificationLength)
                    .isGreaterThanOrEqualTo(minimumJustificationLength);
        });

        assertThat(ALLOWLIST.keySet())
                .as("allowlist entries matching no detected writer. A writer that has since been "
                        + "governed, or a method that was deleted, must lose its entry — an exception that "
                        + "outlives its reason is how an allowlist starts lying.")
                .isSubsetOf(detectWriters(BACKEND_MAIN_ROOT));
    }

    @Test
    @DisplayName("C-3: the scanner fails closed when the source root is missing")
    void whenSourceRootIsMissing_thenScanFailsClosed() {
        Path absent = Path.of("/tmp/opencode/no-such-backend-root-" + System.nanoTime());
        assertThatThrownBy(() -> detectWriters(absent))
                .as("a static check that cannot see the code it watches must fail, never report success")
                .isInstanceOf(IllegalStateException.class);
    }

    // ------------------------------------------------------------------ self-test

    @Test
    @DisplayName("C-3 self-test: a setStatus(SUSPENDED) outside CompanyUserSuspension turns the build RED")
    void whenAnIllicitWriterIsInjected_thenTheScanFlagsIt() throws IOException {
        Path syntheticRoot = Files.createTempDirectory("choke-point-selftest");
        try {
            Path pkg = syntheticRoot.resolve("src/main/java/br/com/fusionlf/ecm/identity/impl/service");
            Files.createDirectories(pkg);
            // The allowed writer: same class name and method name as the allowlist entry.
            Files.writeString(pkg.resolve("CompanyUserSuspension.java"), """
                    package br.com.fusionlf.ecm.identity.impl.service;
                    import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
                    import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
                    public final class CompanyUserSuspension {
                        public static boolean applyGlobalBlock(CompanyUserEntity entity) {
                            entity.setStatus(CompanyUserStatus.SUSPENDED);
                            return true;
                        }
                    }
                    """);
            // The illicit writer: a second setStatus(SUSPENDED) that does NOT pass through the choke point.
            Files.writeString(pkg.resolve("SneakySuspender.java"), """
                    package br.com.fusionlf.ecm.identity.impl.service;
                    import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
                    import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
                    public class SneakySuspender {
                        public void suspend(CompanyUserEntity entity) {
                            entity.setStatus(CompanyUserStatus.SUSPENDED);
                        }
                        public void block(CompanyUserEntity entity) {
                            entity.setStatus(CompanyUserStatus.BLOCKED);
                        }
                    }
                    """);

            Set<String> writers = detectWriters(syntheticRoot);

            assertThat(writers)
                    .as("the scanner must detect the injected writer")
                    .contains("SneakySuspender#suspend");
            assertThat(writers)
                    .as("the choke point must still be detected, and only writes of SUSPENDED count")
                    .contains("CompanyUserSuspension#applyGlobalBlock")
                    .doesNotContain("SneakySuspender#block");

            assertThat(ungoverned(writers))
                    .as("with the injected writer present the build-check MUST be red — this is the "
                            + "self-test that proves the check can fail")
                    .containsExactly("SneakySuspender#suspend");
        } finally {
            deleteRecursively(syntheticRoot);
        }
    }

    // ------------------------------------------------------------------ scanner

    private static Set<String> ungoverned(Set<String> writers) {
        Set<String> ungoverned = new LinkedHashSet<>();
        for (String writer : writers) {
            if (!ALLOWLIST.containsKey(writer)) {
                ungoverned.add(writer);
            }
        }
        return ungoverned;
    }

    /**
     * Every {@code Class#method} in the root's {@code src/main/java} whose body writes a
     * {@code SUSPENDED} membership. Fails closed when the root cannot be read.
     */
    static Set<String> detectWriters(Path backendRoot) {
        if (backendRoot == null || !Files.isDirectory(backendRoot)) {
            throw new IllegalStateException(
                    "SuspensionSourceChokePointTest cannot read the source root " + backendRoot
                            + " — refusing to report success on an unseen tree");
        }
        Set<String> writers = new LinkedHashSet<>();
        for (Path file : mainJavaFiles(backendRoot)) {
            parse(file).forEach((key, body) -> {
                if (writesSuspended(body.code) || writesSuspendedDml(body.raw)) {
                    writers.add(key);
                }
            });
        }
        return writers;
    }

    private static List<Path> mainJavaFiles(Path backendRoot) {
        try (Stream<Path> files = Files.walk(backendRoot)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> path.toString().replace('\\', '/').contains("/src/main/java/"))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("SuspensionSourceChokePointTest could not walk " + backendRoot, e);
        }
    }

    private record Body(String code, String raw) {
    }

    /**
     * The two ways a suspension can be written without the choke point: a typed
     * {@code setStatus(...SUSPENDED)} call, or raw DML naming {@code company_user} and
     * {@code 'SUSPENDED'} in the same method.
     */
    private static final Pattern SUSPENDED_ASSIGNMENT = Pattern.compile(
            "\\.\\s*setStatus\\s*\\(\\s*(?:(?:[A-Za-z_$][\\w$.]*\\.)?CompanyUserStatus\\s*\\.\\s*)?SUSPENDED\\s*\\)");
    private static final Pattern COMPANY_USER_SUSPEND_DML = Pattern.compile(
            "(?is)(?:INSERT\\s+INTO|UPDATE)\\s+company_user\\b[\\s\\S]*?'SUSPENDED'");

    private static boolean writesSuspended(String blankedBody) {
        return SUSPENDED_ASSIGNMENT.matcher(blankedBody).find();
    }

    private static boolean writesSuspendedDml(String commentFreeRawBody) {
        return COMPANY_USER_SUSPEND_DML.matcher(commentFreeRawBody).find();
    }

    /**
     * Splits a source file into methods by brace depth, keeping two views of each body: identifiers
     * with literals blanked (so a javadoc or a string cannot fake a write) and a comment-free raw
     * view (so raw DML inside a string can still be seen). The {@code 1} of {@code depth 1} is "one
     * brace below the type", which is where method bodies live in every file this scans.
     */
    private static Map<String, Body> parse(Path path) {
        String text = read(path);
        String className = path.getFileName().toString().replace(".java", "");
        Map<String, Body> methods = new LinkedHashMap<>();
        String commentFree = stripComments(text);

        int depth = 0;
        String current = null;
        List<String> code = new ArrayList<>();
        List<String> raw = new ArrayList<>();
        List<String> signature = new ArrayList<>();

        for (String line : commentFree.split("\n", -1)) {
            String blanked = blankLiterals(line);
            String trimmed = line.trim();

            if (depth == 1 && current == null && !(trimmed.endsWith(";") && signature.isEmpty())) {
                signature.add(trimmed);
            }
            int opens = count(blanked, '{');
            int closes = count(blanked, '}');

            if (opens > 0 && depth == 1 && current == null) {
                Matcher matcher = IDENTIFIER_CALL.matcher(String.join("", signature));
                String name = "<initializer>";
                while (matcher.find()) {
                    name = matcher.group(1);
                }
                current = name;
                code = new ArrayList<>();
                raw = new ArrayList<>();
                signature = new ArrayList<>();
            } else if (current != null) {
                code.add(blanked);
                raw.add(line);
            }

            depth += opens - closes;

            if (current != null && depth <= 1) {
                methods.put(className + "#" + current,
                        new Body(String.join("\n", code), String.join("\n", raw)));
                current = null;
                signature = new ArrayList<>();
            }
            if (depth == 1 && current == null && trimmed.endsWith(";")) {
                signature = new ArrayList<>();
            }
        }
        return methods;
    }

    private static final Pattern IDENTIFIER_CALL = Pattern.compile("\\b([A-Za-z_$][\\w$]*)\\s*\\(");
    private static final Pattern STRING_LITERAL = Pattern.compile("\"(\\\\.|[^\"\\\\])*\"");
    private static final Pattern CHAR_LITERAL = Pattern.compile("'(\\\\.|[^'\\\\])*'");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("(?s)/\\*.*?\\*/");

    private static String stripComments(String text) {
        String withoutBlocks = BLOCK_COMMENT.matcher(text).replaceAll(" ");
        StringBuilder out = new StringBuilder();
        for (String line : withoutBlocks.split("\n", -1)) {
            int slash = indexOfLineComment(line);
            out.append(slash < 0 ? line : line.substring(0, slash)).append('\n');
        }
        return out.toString();
    }

    private static int indexOfLineComment(String line) {
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < line.length() - 1; i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '"' && !inChar) {
                inString = !inString;
            } else if (c == '\'' && !inString) {
                inChar = !inChar;
            } else if (!inString && !inChar && c == '/' && line.charAt(i + 1) == '/') {
                return i;
            }
        }
        return -1;
    }

    private static String blankLiterals(String line) {
        return CHAR_LITERAL.matcher(STRING_LITERAL.matcher(line).replaceAll("\"\"")).replaceAll("''");
    }

    private static int count(String text, char target) {
        int found = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == target) {
                found++;
            }
        }
        return found;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("SuspensionSourceChokePointTest could not read " + path, e);
        }
    }

    /**
     * Walks up from the Surefire working directory (the module base dir) to the backend reactor —
     * the directory that owns {@code identity/impl/src/main/java}. If it cannot be found the test
     * fails rather than scanning a directory that does not exist.
     */
    private static Path resolveBackendRoot() {
        Path marker = Path.of("identity", "impl", "src", "main", "java",
                "br/com/fusionlf/ecm/identity/impl/service/CompanyUserSuspension.java");
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve(marker))) {
                return dir;
            }
        }
        throw new IllegalStateException("could not locate the backend source root from "
                + Path.of("").toAbsolutePath());
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
