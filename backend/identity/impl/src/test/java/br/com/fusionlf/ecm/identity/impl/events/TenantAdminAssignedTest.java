package br.com.fusionlf.ecm.identity.impl.events;

import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract of {@link TenantAdminAssigned} (bug {@code acl-seed-tenant-no-root},
 * class (c) second half).
 *
 * <p>The event is the <b>only</b> thing {@code identity} says about ACL: it announces
 * that a membership just became an active tenant administrator, and the consumer in
 * {@code access-control} is what closes the root ACL. Payload is minimal and PII-free
 * (ids only), the idempotency key is deterministic per membership, so a redelivery is
 * a no-op instead of a duplicated grant.</p>
 */
class TenantAdminAssignedTest {

    @Test
    @DisplayName("whenSameMembership_thenIdempotencyKeyIsDeterministic")
    void whenSameMembership_thenIdempotencyKeyIsDeterministic() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        assertThat(new TenantAdminAssigned(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(new TenantAdminAssigned(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(companyUserId + ":tenant-admin:v1");
    }

    @Test
    @DisplayName("whenDifferentMemberships_thenIdempotencyKeysDiffer")
    void whenDifferentMemberships_thenIdempotencyKeysDiffer() {
        UUID companyId = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertThat(new TenantAdminAssigned(companyId, first, null).idempotencyKey())
                .isNotEqualTo(new TenantAdminAssigned(companyId, second, null).idempotencyKey());
    }

    @Test
    @DisplayName("whenBuilt_thenPayloadIsMinimalAndPiiFree")
    void whenBuilt_thenPayloadIsMinimalAndPiiFree() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        TenantAdminAssigned event = new TenantAdminAssigned(companyId, companyUserId, by);

        assertThat(event.getEventId()).isNotNull();
        assertThat(event.getVersion()).isEqualTo(1);
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getCompanyUserId()).isEqualTo(companyUserId);
        assertThat(event.getBy()).isEqualTo(by);
        assertThat(event.getAt()).isInstanceOf(Instant.class);
        assertThat(event.getClass().getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType())
                        .isIn(UUID.class, int.class, Instant.class));
    }

    @Test
    @DisplayName("whenCreatedWithoutActor_thenActorIsNullAndKeyStillDeterministic")
    void whenCreatedWithoutActor_thenActorIsNullAndKeyStillDeterministic() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();

        TenantAdminAssigned event = new TenantAdminAssigned(companyId, companyUserId, null);

        assertThat(event.getBy()).isNull();
        assertThat(event.idempotencyKey()).isEqualTo(companyUserId + ":tenant-admin:v1");
    }

    @Test
    @DisplayName("whenTwoInstances_thenEventIdDiffers")
    void whenTwoInstances_thenEventIdDiffers() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();

        assertThat(new TenantAdminAssigned(companyId, companyUserId, null).getEventId())
                .isNotEqualTo(new TenantAdminAssigned(companyId, companyUserId, null).getEventId());
    }
}
