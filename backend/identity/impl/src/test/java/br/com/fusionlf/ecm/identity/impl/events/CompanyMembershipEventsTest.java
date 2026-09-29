package br.com.fusionlf.ecm.identity.impl.events;

import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipBlocked;
import br.com.fusionlf.ecm.identity.api.events.CompanyMembershipRemoved;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract of the membership lifecycle events (SPEC §5.1 / RF-SEC-16, RF-SEC-17).
 *
 * <p>Both are <b>maintenance signals, never authority</b>: the payload carries no
 * grant decision, and authorization reads {@code company_user.status = 'ACTIVE'}
 * on every request through {@code AclMembershipStatusProvider}.</p>
 */
class CompanyMembershipEventsTest {

    @Test
    @DisplayName("whenSameMembership_thenIdempotencyKeyIsDeterministic")
    void whenSameMembership_thenIdempotencyKeyIsDeterministic() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        assertThat(new CompanyMembershipBlocked(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(new CompanyMembershipBlocked(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(companyUserId + ":membership:blocked:v1");
        assertThat(new CompanyMembershipRemoved(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(new CompanyMembershipRemoved(companyId, companyUserId, by).idempotencyKey())
                .isEqualTo(companyUserId + ":membership:removed:v1");
    }

    @Test
    @DisplayName("whenBlockedVsRemoved_thenKeysDiffer")
    void whenBlockedVsRemoved_thenKeysDiffer() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        assertThat(new CompanyMembershipBlocked(companyId, companyUserId, by).idempotencyKey())
                .isNotEqualTo(new CompanyMembershipRemoved(companyId, companyUserId, by).idempotencyKey());
    }

    @Test
    @DisplayName("whenBuilt_thenPayloadIsMinimalAndPiiFree")
    void whenBuilt_thenPayloadIsMinimalAndPiiFree() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        CompanyMembershipBlocked blocked = new CompanyMembershipBlocked(companyId, companyUserId, by);
        CompanyMembershipRemoved removed = new CompanyMembershipRemoved(companyId, companyUserId, by);

        assertThat(blocked.getEventId()).isNotNull();
        assertThat(blocked.getVersion()).isEqualTo(1);
        assertThat(blocked.getCompanyId()).isEqualTo(companyId);
        assertThat(blocked.getCompanyUserId()).isEqualTo(companyUserId);
        assertThat(blocked.getBy()).isEqualTo(by);
        assertThat(blocked.getAt()).isInstanceOf(Instant.class);
        assertThat(removed.getAt()).isInstanceOf(Instant.class);

        assertThat(blocked.getClass().getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType())
                        .isIn(UUID.class, int.class, Instant.class));
        assertThat(removed.getClass().getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType())
                        .isIn(UUID.class, int.class, Instant.class));
    }

    @Test
    @DisplayName("whenTwoInstances_thenEventIdDiffers")
    void whenTwoInstances_thenEventIdDiffers() {
        UUID companyId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        assertThat(new CompanyMembershipBlocked(companyId, companyUserId, by).getEventId())
                .isNotEqualTo(new CompanyMembershipBlocked(companyId, companyUserId, by).getEventId());
        assertThat(new CompanyMembershipRemoved(companyId, companyUserId, by).getEventId())
                .isNotEqualTo(new CompanyMembershipRemoved(companyId, companyUserId, by).getEventId());
    }
}
