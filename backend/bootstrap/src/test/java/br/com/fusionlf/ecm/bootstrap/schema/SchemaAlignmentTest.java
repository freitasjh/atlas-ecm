package br.com.fusionlf.ecm.bootstrap.schema;

import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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
 * TD-01 gate: fails the build when any {@code @Column(name=...)} of a JPA
 * entity has no matching column in the Flyway migrations (company +
 * identity, base versions plus amends).
 *
 * <p>Static gate on purpose: runs in Surefire with zero infrastructure
 * (no Testcontainers, no database). It catches the exact drift class that
 * blocked H3 in onboarding-public B2/B4: {@code plan}, {@code created_by},
 * {@code granted_by} absent from migrations, JSONB columns without
 * {@code @JdbcTypeCode}, and missing Boot starters.
 */
class SchemaAlignmentTest {

    private static final List<Class<?>> ENTITY_CLASSES = List.of(
            CompanyEntity.class,
            UserEntity.class,
            CompanyUserEntity.class,
            CompanyUserRoleEntity.class,
            RoleEntity.class
    );

    private static final Map<String, Set<String>> CRITICAL_COLUMNS = Map.of(
            "company", Set.of("plan", "created_by", "address_json", "settings"),
            "app_user", Set.of("created_by"),
            "company_user_role", Set.of("granted_by", "assigned_at")
    );

    @Test
    @DisplayName("whenEntitiesMapped_thenEveryColumnExistsInMigrations")
    void whenEntitiesMapped_thenEveryColumnExistsInMigrations() {
        Map<String, Set<String>> migrationColumns = loadMigrationColumns();

        assertThat(migrationColumns.keySet())
                .as("migrations must create tables company, app_user, role, company_user, company_user_role")
                .containsAll(Set.of("company", "app_user", "role", "company_user", "company_user_role"));

        List<String> missing = new ArrayList<>();
        for (Class<?> entityClass : ENTITY_CLASSES) {
            String table = tableNameOf(entityClass);
            Set<String> migrated = migrationColumns.getOrDefault(table, Set.of());
            for (String column : entityColumnsOf(entityClass)) {
                if (!migrated.contains(column)) {
                    missing.add(entityClass.getSimpleName() + "." + column
                            + " -> table '" + table + "' has no such column in migrations");
                }
            }
        }

        assertThat(missing)
                .as("entity columns without migration counterpart (add an ALTER TABLE amend, never edit applied migrations)")
                .isEmpty();
    }

    @Test
    @DisplayName("whenCriticalColumnsKnown_thenMigrationsContainThem")
    void whenCriticalColumnsKnown_thenMigrationsContainThem() {
        Map<String, Set<String>> migrationColumns = loadMigrationColumns();

        List<String> missing = new ArrayList<>();
        CRITICAL_COLUMNS.forEach((table, columns) -> {
            Set<String> migrated = migrationColumns.getOrDefault(table, Set.of());
            for (String column : columns) {
                if (!migrated.contains(column)) {
                    missing.add("table '" + table + "' missing critical column '" + column + "'");
                }
            }
        });

        assertThat(missing)
                .as("regression pins: plan / created_by / granted_by broke H3 once and must never regress")
                .isEmpty();
    }

    @Test
    @DisplayName("whenJsonbColumnsMapped_thenJdbcTypeCodeJsonPresent")
    void whenJsonbColumnsMapped_thenJdbcTypeCodeJsonPresent() throws NoSuchFieldException {
        for (String fieldName : List.of("addressJson", "settings")) {
            Field field = CompanyEntity.class.getDeclaredField(fieldName);
            JdbcTypeCode annotation = field.getAnnotation(JdbcTypeCode.class);
            assertThat(annotation)
                    .as("CompanyEntity.%s must carry @JdbcTypeCode(SqlTypes.JSON)", fieldName)
                    .isNotNull();
            assertThat(annotation.value())
                    .as("CompanyEntity.%s must map as SqlTypes.JSON", fieldName)
                    .isEqualTo(SqlTypes.JSON);
        }
    }

    @Test
    @DisplayName("whenBootStarts_thenRequiredStartersAndJpaSettingsPresent")
    void whenBootStarts_thenRequiredStartersAndJpaSettingsPresent() {
        String pom = readFile(findBootstrapPom());
        assertThat(pom)
                .as("bootstrap must depend on spring-boot-starter-data-jpa (was missing and broke Boot)")
                .contains("spring-boot-starter-data-jpa");
        assertThat(pom.contains("flyway-core") || pom.contains("spring-boot-flyway"))
                .as("bootstrap must depend on flyway (flyway-core or spring-boot-flyway)")
                .isTrue();

        String properties = readFile(findApplicationProperties());
        assertThat(properties)
                .as("Flyway owns the schema; Hibernate must never create tables")
                .contains("spring.jpa.hibernate.ddl-auto=none");
        assertThat(properties)
                .as("flyway locations must cover both company and identity migrations")
                .contains("db/migration/company");
        assertThat(properties)
                .as("flyway locations must cover both company and identity migrations")
                .contains("db/migration/identity");
    }

    private static String tableNameOf(Class<?> entityClass) {
        Table table = entityClass.getAnnotation(Table.class);
        assertThat(table)
                .as("%s must carry @Table", entityClass.getSimpleName())
                .isNotNull();
        return table.name().toLowerCase();
    }

    static Set<String> entityColumnsOf(Class<?> entityClass) {
        Set<String> columns = new LinkedHashSet<>();
        for (Class<?> current = entityClass; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                    continue;
                }
                if (field.getAnnotation(Transient.class) != null) {
                    continue;
                }
                Column column = field.getAnnotation(Column.class);
                Id id = field.getAnnotation(Id.class);
                if (column != null && !column.name().isBlank()) {
                    columns.add(column.name().toLowerCase());
                } else if (column != null) {
                    columns.add(field.getName().toLowerCase());
                } else if (id != null) {
                    columns.add(field.getName().toLowerCase());
                }
            }
            if (current.getName().startsWith("java.")) {
                break;
            }
        }
        return columns;
    }

    static Map<String, Set<String>> loadMigrationColumns() {
        List<String> sources = migrationSources();
        assertThat(sources)
                .as("at least one migration SQL source must be found (checked filesystem dbupdate dirs + classpath)")
                .isNotEmpty();
        Map<String, Set<String>> columnsByTable = new LinkedHashMap<>();
        for (String sql : sources) {
            parseCreateTables(sql, columnsByTable);
            parseAlterAddColumns(sql, columnsByTable);
        }
        return columnsByTable;
    }

    private static List<String> migrationSources() {
        List<String> sources = new ArrayList<>();
        for (Path dir : migrationDirs()) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(p -> p.getFileName().toString().endsWith(".sql"))
                        .sorted()
                        .forEach(p -> sources.add(readFile(p)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (sources.isEmpty()) {
            for (String resource : List.of(
                    "db/migration/company/V20260903001__create_company.sql",
                    "db/migration/company/V20260905001__add_plan_column.sql",
                    "db/migration/identity/V20260903002__create_identity.sql",
                    "db/migration/identity/V20260905002__add_missing_columns.sql")) {
                try (var stream = SchemaAlignmentTest.class.getClassLoader().getResourceAsStream(resource)) {
                    if (stream != null) {
                        sources.add(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        return sources;
    }

    private static List<Path> migrationDirs() {
        Path here = Paths.get("").toAbsolutePath();
        return List.of(
                here.resolve("..").resolve("company")
                        .resolve("dbupdate/src/main/resources/db/migration/company").normalize(),
                here.resolve("..").resolve("identity")
                        .resolve("dbupdate/src/main/resources/db/migration/identity").normalize(),
                here.resolve("backend/company/dbupdate/src/main/resources/db/migration/company").normalize(),
                here.resolve("backend/identity/dbupdate/src/main/resources/db/migration/identity").normalize());
    }

    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?i)CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)");
    private static final Pattern ALTER_ADD_COLUMN = Pattern.compile(
            "(?i)ALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?(\\w+)\\s+ADD\\s+COLUMN\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)");
    private static final Set<String> NON_COLUMN_KEYWORDS = Set.of(
            "constraint", "primary", "foreign", "unique", "check", "key", "like", "exclude");

    static void parseCreateTables(String sql, Map<String, Set<String>> columnsByTable) {
        String stripped = stripComments(sql);
        Matcher matcher = CREATE_TABLE.matcher(stripped);
        while (matcher.find()) {
            String table = matcher.group(1).toLowerCase();
            int open = stripped.indexOf('(', matcher.end());
            if (open < 0) {
                continue;
            }
            int depth = 0;
            int close = -1;
            for (int i = open; i < stripped.length(); i++) {
                char c = stripped.charAt(i);
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        close = i;
                        break;
                    }
                }
            }
            if (close < 0) {
                continue;
            }
            Set<String> columns = columnsByTable.computeIfAbsent(table, t -> new LinkedHashSet<>());
            for (String segment : splitTopLevel(stripped.substring(open + 1, close))) {
                String first = firstToken(segment);
                if (!first.isEmpty() && !NON_COLUMN_KEYWORDS.contains(first)) {
                    columns.add(first);
                }
            }
        }
    }

    static void parseAlterAddColumns(String sql, Map<String, Set<String>> columnsByTable) {
        Matcher matcher = ALTER_ADD_COLUMN.matcher(stripComments(sql));
        while (matcher.find()) {
            columnsByTable.computeIfAbsent(matcher.group(1).toLowerCase(), t -> new LinkedHashSet<>())
                    .add(matcher.group(2).toLowerCase());
        }
    }

    private static List<String> splitTopLevel(String body) {
        List<String> segments = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            if (c == ',' && depth == 0) {
                segments.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (!current.toString().isBlank()) {
            segments.add(current.toString());
        }
        return segments;
    }

    private static String firstToken(String segment) {
        String trimmed = segment.strip().replaceAll("^\"", "").replaceAll("^[`\\[]", "");
        int end = 0;
        while (end < trimmed.length()
                && (Character.isLetterOrDigit(trimmed.charAt(end)) || trimmed.charAt(end) == '_')) {
            end++;
        }
        return trimmed.substring(0, end).toLowerCase();
    }

    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder();
        for (String line : sql.split("\n")) {
            int comment = line.indexOf("--");
            out.append(comment < 0 ? line : line.substring(0, comment)).append('\n');
        }
        return out.toString();
    }

    private static Path findBootstrapPom() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(
                here.resolve("pom.xml"),
                here.resolve("bootstrap/pom.xml"),
                here.resolve("backend/bootstrap/pom.xml"))) {
            if (candidate.getFileName().toString().equals("pom.xml")
                    && Files.isRegularFile(candidate)
                    && readFile(candidate).contains("atlas-ecm-bootstrap")) {
                return candidate;
            }
        }
        throw new IllegalStateException("bootstrap pom.xml not found from " + here);
    }

    private static Path findApplicationProperties() {
        Path here = Paths.get("").toAbsolutePath();
        for (Path candidate : List.of(
                here.resolve("src/main/resources/application.properties"),
                here.resolve("bootstrap/src/main/resources/application.properties"),
                here.resolve("backend/bootstrap/src/main/resources/application.properties"))) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("application.properties not found from " + here);
    }

    private static String readFile(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
