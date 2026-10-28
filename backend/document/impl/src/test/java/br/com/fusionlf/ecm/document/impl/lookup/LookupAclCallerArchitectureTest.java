package br.com.fusionlf.ecm.document.impl.lookup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F-1 — the closed caller list of the three inclusive-deleted ACL symbols (ADENDO-03 §8.1(7))
 * exists here as a failing check, not as prose.
 *
 * <h2>Why a test</h2>
 * <p>Surefire already includes {@code **}{@code /*Test*}{@code /*.java} in this reactor, so this
 * runs on every {@code mvn test} and every {@code mvn clean install} with no pom change and
 * nothing for a developer to remember. A rule that only lives in a document is a rule nobody
 * executes, and the defect it prevents — a second caller evaluating READ on a deleted target
 * outside the lookup path — is introduced by a single line in an unrelated class.</p>
 *
 * <h2>What is scanned</h2>
 * <p>Every {@code *.java} under {@code **}{@code /src/main/}{@code **} of the backend reactor.
 * Tests are excluded on purpose: they are allowed to name the symbols to prove their behaviour,
 * and the production surface is what the adendo closes.</p>
 *
 * <h2>Why the file, not the method</h2>
 * <p>The three symbols are declared once, implemented once and called once. The unit of the rule
 * is therefore "which production file may name this symbol at all": declarations and the two
 * implementations that necessarily carry the name are listed, and everything else must be the
 * single caller. A new caller always means a new file (a call site cannot appear as a new method
 * in an already-allowlisted declaration file without changing that file's reason), so the file is
 * an adequate and deliberately coarse unit — it fails louder than a method-keyed check.</p>
 *
 * <h2>Fail-closed</h2>
 * <p>If the backend root cannot be found, the scan fails instead of reporting success on an empty
 * set. The second test guards the guard: the scanner must still SEE the known declaration,
 * implementation and caller files, otherwise the subset assertions above pass vacuously.</p>
 */
class LookupAclCallerArchitectureTest {

    private static final Path BACKEND_ROOT = resolveBackendRoot();

    /**
     * One closed symbol: the production files that may name it, and the single caller the adendo
     * pins.
     */
    private record ClosedSymbol(String symbol, Set<String> allowedFiles, Set<String> nonCallerFiles,
                                String singleCaller) {
    }

    private static final ClosedSymbol LOAD_INCLUDING_DELETED_TARGET = new ClosedSymbol(
            "loadIncludingDeletedTarget",
            Set.of("AclGate.java", "AclGateImpl.java", "DocumentLookupResolver.java"),
            Set.of("AclGate.java", "AclGateImpl.java"),
            "DocumentLookupResolver.java");

    private static final ClosedSymbol DOCUMENT_CHAIN_INCLUDING_DELETED = new ClosedSymbol(
            "documentChainIncludingDeleted",
            Set.of("AclContextAssembler.java", "DocumentLookupResolver.java"),
            Set.of("AclContextAssembler.java"),
            "DocumentLookupResolver.java");

    private static final ClosedSymbol INHERIT_PERMISSIONS_INCLUDING_DELETED = new ClosedSymbol(
            "inheritPermissionsIncludingDeleted",
            Set.of("NodeInheritanceReader.java", "DocumentNodeInheritanceReader.java", "AclGateImpl.java"),
            Set.of("NodeInheritanceReader.java", "DocumentNodeInheritanceReader.java"),
            "AclGateImpl.java");

    private static final List<ClosedSymbol> CLOSED_SYMBOLS = List.of(
            LOAD_INCLUDING_DELETED_TARGET,
            DOCUMENT_CHAIN_INCLUDING_DELETED,
            INHERIT_PERMISSIONS_INCLUDING_DELETED);

    @Test
    @DisplayName("F-1: no production file outside the closed caller list names an inclusive-deleted ACL symbol")
    void whenTheInclusiveDeletedSymbolsAreScanned_thenOnlyTheClosedListNamesThem() {
        Map<String, Set<String>> mentions = scan();

        for (ClosedSymbol closed : CLOSED_SYMBOLS) {
            assertThat(mentions.getOrDefault(closed.symbol(), Set.of()))
                    .as("production files naming '%s'. ADENDO-03 §8.1(7): the caller list is closed in "
                                    + "DocumentLookupResolver. A new caller must not be added — route it through "
                                    + "the lookup or open a new ADR with the reason.",
                            closed.symbol())
                    .isSubsetOf(closed.allowedFiles());
        }
    }

    @Test
    @DisplayName("F-1: the only caller of each symbol is the pinned one")
    void whenTheCallerSetsAreReduced_thenOnlyThePinnedCallerRemains() {
        Map<String, Set<String>> mentions = scan();

        for (ClosedSymbol closed : CLOSED_SYMBOLS) {
            Set<String> callers = new LinkedHashSet<>(mentions.getOrDefault(closed.symbol(), Set.of()));
            callers.removeAll(closed.nonCallerFiles());

            assertThat(callers)
                    .as("callers of '%s' once declarations and implementations are removed", closed.symbol())
                    .isEqualTo(Set.of(closed.singleCaller()));
        }
    }

    @Test
    @DisplayName("F-1: the scanner still sees the declarations, the implementations and the single caller")
    void whenTheScannerRuns_thenTheKnownFilesAreStillFound() {
        Map<String, Set<String>> mentions = scan();

        assertThat(mentions.get("loadIncludingDeletedTarget"))
                .as("guards the guard: an empty scan would make the subset assertions above vacuous")
                .containsExactlyInAnyOrder("AclGate.java", "AclGateImpl.java", "DocumentLookupResolver.java");
        assertThat(mentions.get("documentChainIncludingDeleted"))
                .containsExactlyInAnyOrder("AclContextAssembler.java", "DocumentLookupResolver.java");
        assertThat(mentions.get("inheritPermissionsIncludingDeleted"))
                .containsExactlyInAnyOrder("NodeInheritanceReader.java",
                        "DocumentNodeInheritanceReader.java", "AclGateImpl.java");
    }

    // ------------------------------------------------------------------ scan

    private static Map<String, Set<String>> scan() {
        assertThat(BACKEND_ROOT)
                .as("backend root must be resolvable — a static check that cannot see the code it "
                        + "watches must fail, never report success")
                .isDirectory();

        Map<String, Set<String>> mentions = new LinkedHashMap<>();
        for (ClosedSymbol closed : CLOSED_SYMBOLS) {
            mentions.put(closed.symbol(), new LinkedHashSet<>());
        }

        try (Stream<Path> files = Files.walk(BACKEND_ROOT)) {
            files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(LookupAclCallerArchitectureTest::isMainSource)
                    .forEach(path -> collect(path, mentions));
        } catch (IOException e) {
            throw new UncheckedIOException("F-1 could not read " + BACKEND_ROOT, e);
        }
        return mentions;
    }

    private static void collect(Path path, Map<String, Set<String>> mentions) {
        String code = blankCommentsAndLiterals(read(path));
        String fileName = path.getFileName().toString();
        for (Map.Entry<String, Set<String>> entry : mentions.entrySet()) {
            if (code.contains(entry.getKey())) {
                entry.getValue().add(fileName);
            }
        }
    }

    private static boolean isMainSource(Path path) {
        String normalized = path.toString().replace('\\', '/');
        return normalized.contains("/src/main/");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("F-1 could not read " + path, e);
        }
    }

    /**
     * Removes comments (so a javadoc that merely names a symbol is not a caller) and blanks string
     * and char literals (so a log message or a query fragment is not a caller either). Line based:
     * block comments are tracked across lines, and literals are blanked before the {@code //} cut
     * so a URL inside a string cannot truncate the rest of the line.
     */
    private static String blankCommentsAndLiterals(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean inBlockComment = false;
        for (String line : text.split("\n", -1)) {
            String current = line;
            if (inBlockComment) {
                int end = current.indexOf("*/");
                if (end < 0) {
                    out.append('\n');
                    continue;
                }
                current = current.substring(end + 2);
                inBlockComment = false;
            }
            current = blankLiterals(current);
            int block = current.indexOf("/*");
            if (block >= 0) {
                int end = current.indexOf("*/", block + 2);
                if (end < 0) {
                    current = current.substring(0, block);
                    inBlockComment = true;
                } else {
                    current = current.substring(0, block) + current.substring(end + 2);
                }
            }
            int lineComment = current.indexOf("//");
            if (lineComment >= 0) {
                current = current.substring(0, lineComment);
            }
            out.append(current).append('\n');
        }
        return out.toString();
    }

    private static String blankLiterals(String line) {
        return line.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"")
                .replaceAll("'(\\\\.|[^'\\\\])*'", "''");
    }

    private static Path resolveBackendRoot() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (isBackendRoot(dir)) {
                return dir;
            }
            Path nested = dir.resolve("backend");
            if (isBackendRoot(nested)) {
                return nested;
            }
        }
        return Path.of("backend");
    }

    private static boolean isBackendRoot(Path dir) {
        return Files.isDirectory(dir.resolve("document/impl/src/main/java"))
                && Files.isDirectory(dir.resolve("access-control/impl/src/main/java"));
    }
}
