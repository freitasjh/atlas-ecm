package br.com.fusionlf.ecm.accesscontrol.api.domain.audit;

import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclAuditCatalogTest {

    @Test
    @DisplayName("whenAuditCatalogsRead_thenValuesAreClosedAndSeparated")
    void whenAuditCatalogsRead_thenValuesAreClosedAndSeparated() {
        assertThat(AclOperationAction.values()).containsExactly(
                AclOperationAction.GRANT_REPLACE,
                AclOperationAction.GRANT_INHERITANCE,
                AclOperationAction.GRANT_DELETE,
                AclOperationAction.REVOCATION,
                AclOperationAction.MOVE_RESET);
        assertThat(AclEventAction.values()).containsExactly(
                AclEventAction.GRANT_ADDED,
                AclEventAction.GRANT_UPDATED,
                AclEventAction.GRANT_REMOVED,
                AclEventAction.EVERYONE_EXPOSE,
                AclEventAction.EVERYONE_REVOKE,
                AclEventAction.UNKNOWN);
        assertThat(AclAuditOutcome.values()).containsExactly(
                AclAuditOutcome.SUCCESS,
                AclAuditOutcome.REJECTED,
                AclAuditOutcome.FAILED);
    }

    @Test
    @DisplayName("whenUnknownRequestedForAggregate_thenOperationActionAndOutcomeRejectIt")
    void whenUnknownRequestedForAggregate_thenOperationActionAndOutcomeRejectIt() {
        assertThatThrownBy(() -> AclOperationAction.valueOf("UNKNOWN"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AclAuditOutcome.valueOf("UNKNOWN"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("whenAuditPortRead_thenItAcceptsOneAggregateAndItsChildren")
    void whenAuditPortRead_thenItAcceptsOneAggregateAndItsChildren() throws NoSuchMethodException {
        assertThat(AclAuditService.class.isInterface()).isTrue();
        assertThat(AclAuditService.class.getMethod("record", AclAuditOperation.class, List.class)
                .getParameterTypes()).containsExactly(AclAuditOperation.class, List.class);
    }

    @Test
    @DisplayName("whenUnknownSubjectRejected_thenOnlyChildEventCanRepresentIt")
    void whenUnknownSubjectRejected_thenOnlyChildEventCanRepresentIt() {
        UUID operationId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        AclAuditEvent event = AclAuditEvent.rejectedUnknownSubject(
                UUID.randomUUID(), operationId, companyId, java.time.Instant.parse("2026-09-24T10:00:00Z"));

        assertThat(event.eventAction()).isEqualTo(AclEventAction.UNKNOWN);
        assertThat(event.subject().type()).isEqualTo("UNKNOWN");
        assertThat(event.outcome()).isEqualTo(AclAuditOutcome.REJECTED);
    }
}
