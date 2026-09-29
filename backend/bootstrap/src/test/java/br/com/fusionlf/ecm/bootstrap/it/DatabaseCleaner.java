package br.com.fusionlf.ecm.bootstrap.it;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

/**
 * Truncates every application table between IT methods. Uses
 * {@code TRUNCATE ... CASCADE} (never {@code repository.deleteAll()}), keeping
 * {@code flyway_schema_history} intact so migrations are not re-run.
 */
public final class DatabaseCleaner {

    private static final String SYSTEM_TABLES = "flyway_schema_history";

    private static volatile List<String> cachedTables;

    private DatabaseCleaner() {
    }

    public static void reset(JdbcTemplate jdbcTemplate) {
        List<String> tables = cachedTables;
        if (tables == null) {
            tables = jdbcTemplate.queryForList(
                    "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename <> ?",
                    String.class, SYSTEM_TABLES);
            if (tables.isEmpty()) {
                return;
            }
            tables = List.copyOf(tables);
            cachedTables = tables;
        }
        String joined = String.join(", ", tables);
        jdbcTemplate.execute("TRUNCATE TABLE " + joined + " RESTART IDENTITY CASCADE");
    }
}
