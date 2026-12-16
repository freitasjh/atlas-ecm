package br.com.fusionlf.ecm.audit.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit gate for {@link AuditAction} (COV-001, TDD-first): the enum is the only
 * source of action literals in the codebase -- one persisted endpoint maps to
 * exactly one literal (ADR-002 section 3.2 families per controller).
 */
class AuditActionTest {

    private static final Set<AuditAction> EXPECTED = EnumSet.of(
            // metadata -- DocumentTypeController (8 persisted writes)
            AuditAction.DOCUMENT_TYPE_CREATED, AuditAction.DOCUMENT_TYPE_UPDATED,
            AuditAction.DOCUMENT_TYPE_DELETED, AuditAction.FIELD_ADDED,
            AuditAction.FIELD_UPDATED, AuditAction.FIELD_REMOVED,
            // identity -- CompanyUserController (7)
            AuditAction.COMPANY_USER_CREATED, AuditAction.COMPANY_USER_UPDATED,
            AuditAction.COMPANY_USER_DELETED, AuditAction.COMPANY_USER_BLOCKED,
            AuditAction.COMPANY_USER_UNBLOCKED, AuditAction.COMPANY_USER_ROLE_GRANTED,
            AuditAction.COMPANY_USER_ROLE_REVOKED,
            // identity -- UserController (3 writes; no DELETE endpoint exists -- batch 5.1
            // removed the dead USER_DELETED literal instead of inventing a path)
            AuditAction.USER_CREATED, AuditAction.USER_UPDATED,
            AuditAction.PASSWORD_CHANGED,
            // organization -- GroupController + GroupMemberController (6)
            AuditAction.GROUP_CREATED, AuditAction.GROUP_UPDATED, AuditAction.GROUP_DELETED,
            AuditAction.GROUP_MEMBER_ADDED, AuditAction.GROUP_MEMBER_REMOVED,
            // document -- FolderControllerV1 (4)
            AuditAction.FOLDER_CREATED, AuditAction.FOLDER_UPDATED, AuditAction.FOLDER_MOVED,
            AuditAction.FOLDER_DELETED,
            // document -- DocumentControllerV1 (4 + download)
            AuditAction.DOCUMENT_CREATED, AuditAction.DOCUMENT_UPDATED,
            AuditAction.DOCUMENT_DELETED, AuditAction.DOCUMENT_STATUS_CHANGED,
            AuditAction.DOCUMENT_DOWNLOADED,
            // document -- DocumentLockControllerV1 (4)
            AuditAction.DOCUMENT_CHECKED_OUT, AuditAction.DOCUMENT_CHECKED_IN,
            AuditAction.DOCUMENT_LOCK_RELEASED, AuditAction.DOCUMENT_FORCE_UNLOCKED,
            // document -- DocumentVersionControllerV1 (2)
            AuditAction.VERSION_CREATED, AuditAction.VERSION_RESTORED,
            // access-control -- NodePermissionController + DocumentPermissionController
            AuditAction.PERMISSION_GRANTED, AuditAction.PERMISSION_REVOKED,
            AuditAction.PERMISSION_REPLACED,
            // company -- CompanyController (2 persisted writes; delete() only deactivates
            // via COMPANY_UPDATED -- batch 5.1 removed the dead COMPANY_DELETED literal)
            AuditAction.COMPANY_CREATED, AuditAction.COMPANY_UPDATED,
            // registration -- RegistrationController (1)
            AuditAction.COMPANY_REGISTERED,
            // C-11 ADR-001 -- retention purge + legal holds (5; execution itself is not a literal)
            AuditAction.RETENTION_PURGE_REQUESTED, AuditAction.RETENTION_PURGE_CONFIRMED,
            AuditAction.RETENTION_PURGE_REJECTED, AuditAction.LEGAL_HOLD_PLACED,
            AuditAction.LEGAL_HOLD_RELEASED);

    @Test
    @DisplayName("enum freezes exactly the ADR-002 section 3.2 literals minus dead ones (42) plus C-11 (5) = 47")
    void whenInspected_thenExactlyFrozenLiterals() {
        assertThat(EnumSet.allOf(AuditAction.class)).isEqualTo(EXPECTED);
        assertThat(AuditAction.values()).hasSize(47);
    }

    @Test
    @DisplayName("every literal fits the audit_event action CHECK (uppercase, max 64)")
    void whenInspected_thenEveryNameMatchesDbCheck() {
        Set<String> invalid = EnumSet.allOf(AuditAction.class).stream()
                .map(Enum::name)
                .filter(name -> !name.matches("^[A-Z][A-Z0-9_]{0,63}$"))
                .collect(Collectors.toSet());

        assertThat(invalid)
                .as("every AuditAction name must match ck_audit_event_action")
                .isEmpty();
    }

    @Test
    @DisplayName("no generic or login/logout literals (named exceptions stay out)")
    void whenInspected_thenNoGenericOrAuthLiterals() {
        Set<String> names = EnumSet.allOf(AuditAction.class).stream()
                .map(Enum::name)
                .collect(Collectors.toSet());

        assertThat(names).doesNotContain("WRITE", "LOGIN", "LOGIN_SUCCEEDED",
                "LOGIN_FAILED", "LOGOUT", "UPDATED", "DELETED");
    }

    @Test
    @DisplayName("AuditOutcome freezes the ADR-001 vocabulary (SUCCESS/REJECTED/FAILED)")
    void whenOutcomeInspected_thenFrozenVocabulary() {
        assertThat(AuditOutcome.values())
                .containsExactly(AuditOutcome.SUCCESS, AuditOutcome.REJECTED, AuditOutcome.FAILED);
    }
}
