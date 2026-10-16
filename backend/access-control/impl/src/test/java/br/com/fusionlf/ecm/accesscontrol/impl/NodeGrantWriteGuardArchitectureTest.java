package br.com.fusionlf.ecm.accesscontrol.impl;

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

/**
 * G-06 — every writer of {@code node_grant} in this module passes through
 * {@code RootWriteGuard}, or is on the allowlist with a written reason why it is safe.
 *
 * <h2>Why this is a test and not a script</h2>
 * <p>It is a test on purpose. Surefire in this reactor already includes {@code **}{@code /*Test*}{@code /*.java}
 * and runs on every {@code mvn test} and {@code mvn clean install}, with no {@code pom.xml} change and
 * nothing for a developer to remember to execute. A check that lives in a shell script is a check
 * nobody runs, and a check nobody runs is indistinguishable from no check: it cannot fail a build, it
 * cannot fail a review, and it decays silently the first time a writer is added after it. The defect
 * it exists to prevent is a <em>regression of a rule</em>, and a regression of a rule is only
 * preventable if the rule sits inside the gate.</p>
 *
 * <h2>Why it resolves the guard per METHOD, not per class</h2>
 * <p>This is the whole point, and the naive version of the check gets it exactly wrong.
 * {@code NodeGrantServiceImpl} references {@code RootWriteGuard} — for inheritance, in
 * {@code setInheritance} — while its two {@code node_grant} writers, {@code deleteAllForResources} and
 * {@code ensureCreatorManage}, never consult it. A class-level "does this file mention the guard?"
 * test would answer <em>yes</em> for the two methods the P0 was actually about, and the regression it
 * exists to prevent would sail straight through. So the unit here is the method: a writer is governed
 * when its own body reaches the guard, directly or through a private helper of the same file, and
 * only then.</p>
 *
 * <h2>What counts as a writer</h2>
 * <p>Three shapes, because the table can be written three ways in this module: a mutating call on a
 * {@code NodeGrantRepository}, a mutating call on the {@code NodeGrantService} port, and raw DML
 * naming {@code node_grant} inside a string. Missing the third would leave
 * {@code RootGrantSeederImpl} — which writes the root's grants with {@code INSERT INTO node_grant} and
 * never touches the repository at all — completely unchecked, and that is the one class whose writes
 * land on the root by design.</p>
 *
 * <h2>Why the allowlist cannot rot</h2>
 * <p>Two properties, both asserted below. An entry with a blank reason fails, so nobody can silence a
 * writer by writing a name and nothing else; and an entry that no longer matches a detected writer
 * fails too, so a writer that later <em>did</em> get guarded — or a method deleted outright — cannot
 * sit in the list forever pretending to be an exception. The allowlist is a list of live exceptions,
 * and the second assertion is what keeps it live.</p>
 *
 * <h2>Fail-closed</h2>
 * <p>If the source root cannot be found, this test fails. A static check that cannot see the code it
 * watches must not report success: that is the shape of a green light wired to nothing.</p>
 */
class NodeGrantWriteGuardArchitectureTest {

    private static final Path SOURCE_ROOT = resolveSourceRoot();

    /**
     * The writers of {@code node_grant} that deliberately do not consult
     * {@code RootWriteGuard}, and why each one is safe. Every sentence here is a claim about a
     * specific, checkable property of that method — not a "looks fine".
     *
     * <p>The two the P0 batch named ({@code ensureCreatorManage}, {@code deleteAllForResources}) and the
     * four it did not ({@code purgeOrphans}, {@code onGroupDeleted}, {@code revokeCapturedLegacySeeds},
     * {@code grantActiveAdmins}, {@code grantCreator}) are all here, because the check found the
     * unlisted ones and an allowlist has to answer for what the check actually sees, not only for what
     * the batch happened to know about.</p>
     */
    private static final Map<String, String> ALLOWLIST = buildAllowlist();

    private static Map<String, String> buildAllowlist() {
        Map<String, String> allowed = new LinkedHashMap<>();

        allowed.put("NodeGrantServiceImpl#ensureCreatorManage",
                "Creation-time auto-grant inside the creating transaction, and ADDITIVE: it inserts a MANAGE "
                        + "row whose subject is the creator's own company_user, or raises an existing row of that "
                        + "same subject to MANAGE. It removes no carrier and never writes subject_everyone, so it "
                        + "cannot make EVERYONE the sole carrier. An additive write needs no last-manage guard: "
                        + "there is no prior state it can strand.");

        allowed.put("NodeGrantServiceImpl#deleteAllForResources",
                "Bulk removal that REPLACES grants. Reachable on the root only via rename, move or delete of the "
                        + "root itself, and all three answer 422 ROOT_IMMUTABLE in FolderServiceImpl (:219 "
                        + "rename, :449 move, :529 delete) before this is ever called. Its only other caller is "
                        + "OrphanGrantCleaner, which by construction passes resource ids whose folder/document row "
                        + "no longer exists, so they cannot be the root either.");

        allowed.put("OrphanGrantCleaner#purgeOrphans",
                "Delegates to NodeGrantService#deleteAllForResources with ids taken from findOrphanResourceIds, "
                        + "whose query is an anti-join (NOT EXISTS on folders/documents). A resource whose row is "
                        + "gone cannot be the tenant root, which is precisely the row that must exist. No separate "
                        + "guard is needed here for the same reason the callee needs none.");

        allowed.put("MembershipGrantRevocationListener#onGroupDeleted",
                "Revokes the group subject in bulk, and is READER-NEUTRAL rather than safe. GroupServiceImpl "
                        + "hard-deletes the group row (:263) and publishes GroupDeleted (:266) in the same "
                        + "transaction, so the reader's own `og.status = 'ACTIVE'` join has already stopped counting "
                        + "that group MANAGE whether or not this row is deleted; removing the row changes no verdict "
                        + "the reader gives. The group DELETE itself can strand the root — that vector lives in the "
                        + "organization context and is raised as an H4 finding, not waved through here.");

        allowed.put("NodeGrantSeedLifecycleService#revokeCapturedLegacySeeds",
                "The migration-reversal path. It deletes a row only when isProvenLegacyEveryoneGrant holds — "
                        + "subject_everyone AND grant_origin = LEGACY_SEED AND resource/level equal to the captured "
                        + "manifest — so every row it removes is an EVERYONE row. Removing an EVERYONE row can only "
                        + "move the root AWAY from the dead state, never toward it.");

        allowed.put("RootGrantSeederImpl#grantActiveAdmins",
                "Raw `INSERT INTO node_grant` against the root (f.code = 'ROOT'), and ADDITIVE like the auto-grant: "
                        + "it inserts level 4 rows whose subject_user_id is an ACTIVE company_user with an ACTIVE "
                        + "app_user, and fails closed when the inserted count does not match the active admin count. "
                        + "It removes nothing, so it cannot produce a state the reader rejects.");

        allowed.put("RootGrantSeederImpl#grantCreator",
                "Same shape as grantActiveAdmins and for the same reason: an additive level-4 INSERT for an ACTIVE "
                        + "creator, with a hard failure when the count is not 1. It is the provisioner, not a mutator "
                        + "of an existing carrier set.");

        allowed.put("RootGrantSeederImpl#grantEveryoneBaseline",
                "BE-03 / ADR-024: writes the system-owned ROOT_BASELINE on the tenant root only (f.code = 'ROOT'), "
                        + "an EVERYONE grant at level 2 (WRITE). ON CONFLICT DO NOTHING makes it idempotent and it "
                        + "removes nothing, so it cannot strand the root; MANAGE is never written for EVERYONE, so the "
                        + "reader's subject_everyone = FALSE predicate is untouched (admin active => root usable).");

        return allowed;
    }

    // ------------------------------------------------------------------ the rule

    @Test
    @DisplayName("G-06: every writer of node_grant reaches RootWriteGuard or is justified on the allowlist")
    void whenEveryNodeGrantWriterIsAudited_thenAllAreGovernedOrJustified() {
        Map<String, Method> writers = detectWriters();

        assertThat(writers)
                .as("the scan must SEE the writers — an empty result means the scanner is broken, not "
                        + "that the module is clean")
                .isNotEmpty();

        List<String> unguarded = writers.entrySet().stream()
                .filter(entry -> !reachesRootWriteGuard(entry.getValue()))
                .map(Map.Entry::getKey)
                .filter(candidate -> !ALLOWLIST.containsKey(candidate))
                .toList();

        assertThat(unguarded)
                .as("node_grant writers that write without RootWriteGuard and without a written reason. "
                        + "Either route the write through RootWriteGuard, or — if the method genuinely "
                        + "cannot strand the root — add it to ALLOWLIST with the reason it is safe.")
                .isEmpty();
    }

    @Test
    @DisplayName("G-06: no allowlist entry is a bare name, and none of them is stale")
    void whenTheAllowlistIsAudited_thenEveryEntryIsJustifiedAndLive() {
        // A blank check is not enough. "ok" is not blank and justifies nothing, and it is exactly
        // what gets typed to silence a writer at 17h with a failing build. The floor below is a
        // proxy: a real justification names the property that makes the writer safe, and any such
        // sentence clears it comfortably. The point is not the number — it is that the check cannot
        // be satisfied by typing a word.
        final int minimumJustificationLength = 120;
        ALLOWLIST.forEach((writer, reason) -> {
            assertThat(reason)
                    .as("allowlist entry '%s' must carry the reason it is safe", writer)
                    .isNotBlank();
            assertThat(reason.strip().length())
                    .as("allowlist entry '%s' carries %d chars; a real justification names the "
                            + "property that makes this writer safe and clears %d", writer,
                            reason.strip().length(), minimumJustificationLength)
                    .isGreaterThanOrEqualTo(minimumJustificationLength);
        });

        Map<String, Method> writers = detectWriters();
        assertThat(ALLOWLIST.keySet())
                .as("allowlist entries matching no detected writer. A writer that has since been governed, "
                        + "or a method that was deleted, must lose its entry — an exception that outlives "
                        + "its reason is how an allowlist starts lying.")
                .isSubsetOf(writers.keySet());
    }

    @Test
    @DisplayName("G-06: the writers this check exists for are still detected and still classified")
    void whenTheScannerRuns_thenTheKnownWritersAreStillFound() {
        // Guards the guard: a scanner that silently stopped matching would let the two tests above
        // pass on an empty set. These are the writers the P0 batch identified by hand.
        Map<String, Method> writers = detectWriters();
        assertThat(writers.keySet())
                .contains("PermissionApplicationServiceImpl#replaceAll",
                        "PermissionApplicationServiceImpl#deleteGrant",
                        "NodeGrantServiceImpl#ensureCreatorManage",
                        "NodeGrantServiceImpl#deleteAllForResources");

        // The pair whose divergence WAS the P0: both must still resolve to guarded.
        assertThat(reachesRootWriteGuard(writers.get("PermissionApplicationServiceImpl#replaceAll")))
                .as("replaceAll must reach RootWriteGuard, directly or via requireLastManage").isTrue();
        assertThat(reachesRootWriteGuard(writers.get("PermissionApplicationServiceImpl#deleteGrant")))
                .as("deleteGrant must reach RootWriteGuard, via requireAnotherManageOnClosedNode").isTrue();

        // And the counter-example that a class-level check would get wrong: this class DOES reference
        // the guard, and these two writers still do not reach it.
        assertThat(reachesRootWriteGuard(writers.get("NodeGrantServiceImpl#ensureCreatorManage")))
                .as("ensureCreatorManage is additive; it must stay on the allowlist, not pass as "
                        + "'governed' merely because its class mentions the guard").isFalse();
    }

    // ------------------------------------------------------------------ resolution

    /**
     * {@code true} when the method's own body reaches {@code RootWriteGuard}, directly or by calling a
     * helper of the same file that does. Cycle-safe, because a same-file call graph can be cyclic
     * through overloads and a cycle must not hang the build.
     */
    private boolean reachesRootWriteGuard(Method method) {
        return reaches(method, new LinkedHashSet<>());
    }

    private boolean reaches(Method method, Set<String> visited) {
        if (!visited.add(method.name())) {
            return false;
        }
        if (method.body().contains("RootWriteGuard") || method.body().contains("rootWriteGuard")) {
            return true;
        }
        for (String callee : method.calls()) {
            Method target = method.declaringFile().methodsByName().get(callee);
            if (target != null && reaches(target, visited)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ scanning

    private record Method(String name, String body, String rawBody, JavaFile declaringFile,
                          Set<String> calls) {
        private Method withOwner(JavaFile owner) {
            return new Method(name, body, rawBody, owner, calls);
        }
    }

    /**
     * Deliberately a class, not a record: the methods point back at their file, so the file's method
     * map cannot be an immutable constructor argument. The map is filled in after construction, and
     * {@link #methodsByName()} hands back the live one.
     */
    private static final class JavaFile {
        private final Path path;
        private final String text;
        private final Map<String, Method> methods = new LinkedHashMap<>();

        private JavaFile(Path path, String text) {
            this.path = path;
            this.text = text;
        }

        private Path path() {
            return path;
        }

        private String text() {
            return text;
        }

        private Map<String, Method> methodsByName() {
            return methods;
        }
    }

    private static final Pattern REPO_MUTATION = Pattern.compile(
            "\\b(\\w+)\\s*\\.\\s*(save|saveAll|update|updateAll|delete|deleteById|deleteAll|deleteAllById"
                    + "|savedAndFlush|updateAndFlush|saveNativeQuery|deleteByIdAndCompany|deleteByResource"
                    + "|deleteByGroupSubject|deleteByResourcesBulk)\\s*\\(");

    private static final Pattern PORT_MUTATION = Pattern.compile(
            "\\b(\\w+)\\s*\\.\\s*(replace|deleteGrant|setInheritance|deleteAllForResources"
                    + "|ensureCreatorManage)\\s*\\(");

    private static final Pattern RAW_DML = Pattern.compile(
            "\\b(?:INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+node_grant\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern REPO_FIELD = Pattern.compile("NodeGrantRepository\\s+(\\w+)");
    private static final Pattern PORT_FIELD = Pattern.compile("NodeGrantService\\s+(\\w+)");
    private static final Pattern IDENTIFIER_CALL = Pattern.compile("\\b([A-Za-z_$][\\w$]*)\\s*\\(");
    private static final Pattern STRING_LITERAL = Pattern.compile("\"(\\\\.|[^\"\\\\])*\"");
    private static final Pattern CHAR_LITERAL = Pattern.compile("'(\\\\.|[^'\\\\])*'");

    private Map<String, Method> detectWriters() {
        Map<String, Method> writers = new LinkedHashMap<>();
        for (JavaFile file : parse(SOURCE_ROOT)) {
            Set<String> repos = capture(file.text(), REPO_FIELD);
            Set<String> ports = capture(file.text(), PORT_FIELD);
            String simpleName = file.path().getFileName().toString().replace(".java", "");

            for (Method method : file.methodsByName().values()) {
                if (writes(method, repos, ports)) {
                    writers.put(simpleName + "#" + method.name(), method);
                }
            }
        }
        return writers;
    }

    private boolean writes(Method method, Set<String> repos, Set<String> ports) {
        Matcher repo = REPO_MUTATION.matcher(method.body());
        while (repo.find()) {
            if (repos.contains(repo.group(1))) {
                return true;
            }
        }
        Matcher port = PORT_MUTATION.matcher(method.body());
        while (port.find()) {
            if (ports.contains(port.group(1))) {
                return true;
            }
        }
        // Raw DML is matched on the UNBLANKED body: the statement lives inside a string literal, and a
        // scanner that blanks literals cannot see it.
        return RAW_DML.matcher(method.rawBody()).find();
    }

    private List<JavaFile> parse(Path sourceRoot) {
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            return files.filter(path -> path.toString().endsWith(".java"))
                    .map(this::parseFile)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("G-06 could not read " + sourceRoot, e);
        }
    }

    /**
     * Splits a source file into methods by brace depth, keeping two views of each body: one with
     * literals blanked (safe to scan for identifiers) and one raw (needed to see SQL). The two are
     * not interchangeable.
     */
    private JavaFile parseFile(Path path) {
        String text = read(path);
        Map<String, Method> collected = new LinkedHashMap<>();
        int depth = 0;
        String current = null;
        List<String> code = new ArrayList<>();
        List<String> raw = new ArrayList<>();
        List<String> signature = new ArrayList<>();

        for (String line : text.split("\n", -1)) {
            String withoutComment = stripLineComment(line);
            String blanked = blankLiterals(withoutComment);
            String trimmed = withoutComment.trim();

            if (depth == 1 && current == null && !(trimmed.endsWith(";") && signature.isEmpty())) {
                signature.add(trimmed);
            }
            int opens = count(blanked, '{');
            int closes = count(blanked, '}');

            if (opens > 0 && depth == 1 && current == null) {
                Matcher matcher = IDENTIFIER_CALL.matcher(String.join("", signature));
                String name = "<class-initializer>";
                while (matcher.find()) {
                    name = matcher.group(1);
                }
                current = name;
                code = new ArrayList<>();
                raw = new ArrayList<>();
                signature = new ArrayList<>();
            } else if (current != null) {
                code.add(blanked);
                raw.add(withoutComment);
            }

            depth += opens - closes;

            if (current != null && depth <= 1) {
                String body = String.join("\n", code);
                collected.put(current, new Method(current, body, String.join("\n", raw), null,
                        calledNames(body)));
                current = null;
                signature = new ArrayList<>();
            }
            if (depth == 1 && current == null && trimmed.endsWith(";")) {
                signature = new ArrayList<>();
            }
        }

        // Second pass: the file exists now, so every method can be re-bound with a pointer to it.
        JavaFile file = new JavaFile(path, text);
        collected.forEach((name, method) -> file.methodsByName().put(name, method.withOwner(file)));
        return file;
    }

    private static Set<String> calledNames(String body) {
        Set<String> calls = new LinkedHashSet<>();
        Matcher matcher = IDENTIFIER_CALL.matcher(body);
        while (matcher.find()) {
            calls.add(matcher.group(1));
        }
        return calls;
    }

    private static Set<String> capture(String text, Pattern pattern) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("G-06 could not read " + path, e);
        }
    }

    /**
     * Surefire's working directory is the module base dir, so {@code src/main/java} resolves directly.
     * The walk upwards is a fallback for a different launcher, and the final assertion is the one that
     * matters: if the source root is not there, the check fails rather than passing on nothing.
     */
    private static Path resolveSourceRoot() {
        Path candidate = Path.of("src", "main", "java");
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isDirectory(dir.resolve(candidate))
                    && Files.isRegularFile(dir.resolve(candidate)
                    .resolve("br/com/fusionlf/ecm/accesscontrol/impl/service/RootWriteGuard.java"))) {
                return dir.resolve(candidate);
            }
        }
        return candidate;
    }

    private static String stripLineComment(String line) {
        int slash = line.indexOf("//");
        return slash >= 0 ? line.substring(0, slash) : line;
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
}
