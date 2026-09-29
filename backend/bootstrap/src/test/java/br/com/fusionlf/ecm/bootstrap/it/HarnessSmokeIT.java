package br.com.fusionlf.ecm.bootstrap.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-08a smoke test: proves the IT harness boots the full Spring context with a
 * real PostgreSQL 16 container, applies the six Flyway locations (including the
 * E1 access-control migration) and exposes MockMvc.
 */
class HarnessSmokeIT extends AbstractIT {

    @Test
    @DisplayName("whenContextUp_thenFlywaySixLocationsAndMockMvc")
    void whenContextUp_thenFlywaySixLocationsAndMockMvc() {
        assertThat(mockMvc).isNotNull();
        assertThat(jdbcTemplate).isNotNull();

        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260912001'", Integer.class);
        assertThat(applied)
                .as("access-control migration V20260912001 must be applied by the 6th Flyway location")
                .isEqualTo(1);

        Integer grants = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant", Integer.class);
        assertThat(grants).isNotNull().isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("whenReset_thenApplicationTablesEmptyAndHistoryKept")
    void whenReset_thenApplicationTablesEmptyAndHistoryKept() {
        resetDatabase();

        Integer grants = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant", Integer.class);
        assertThat(grants).isZero();
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20260912001'", Integer.class);
        assertThat(applied)
                .as("DatabaseCleaner must never truncate flyway_schema_history")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("whenProcessedEventRedelivered_thenSingleRow")
    void whenProcessedEventRedelivered_thenSingleRow() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO processed_event (consumer, idempotency_key, event_id) "
                + "VALUES ('acl-revocation', 'k:v1', ?) ON CONFLICT (consumer, idempotency_key) DO NOTHING",
                java.util.UUID.randomUUID());
        jdbcTemplate.update("INSERT INTO processed_event (consumer, idempotency_key, event_id) "
                + "VALUES ('acl-revocation', 'k:v1', ?) ON CONFLICT (consumer, idempotency_key) DO NOTHING",
                java.util.UUID.randomUUID());

        Integer rows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM processed_event", Integer.class);
        assertThat(rows).isEqualTo(1);
    }
}
