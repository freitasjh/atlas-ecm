package br.com.fusionlf.ecm.audit.api.domain;

/**
 * The only source of {@code audit_event.action} literals in the codebase
 * (ADR-002 section 3.2): one persisted endpoint maps to exactly one literal,
 * grouped by the families of its controller. Every name matches the
 * {@code ck_audit_event_action} CHECK ({@code ^[A-Z][A-Z0-9_]{0,63}$}).
 * Login/logout have no literal this wave -- they are named exceptions that
 * persist nothing (ADR-002 section 3.2).
 */
public enum AuditAction {

    // metadata -- DocumentTypeController
    DOCUMENT_TYPE_CREATED,
    DOCUMENT_TYPE_UPDATED,
    DOCUMENT_TYPE_DELETED,
    FIELD_ADDED,
    FIELD_UPDATED,
    FIELD_REMOVED,

    // identity -- CompanyUserController
    COMPANY_USER_CREATED,
    COMPANY_USER_UPDATED,
    COMPANY_USER_DELETED,
    COMPANY_USER_BLOCKED,
    COMPANY_USER_UNBLOCKED,
    COMPANY_USER_ROLE_GRANTED,
    COMPANY_USER_ROLE_REVOKED,

    // identity -- UserController
    USER_CREATED,
    USER_UPDATED,
    PASSWORD_CHANGED,

    // organization -- GroupController + GroupMemberController
    GROUP_CREATED,
    GROUP_UPDATED,
    GROUP_DELETED,
    GROUP_MEMBER_ADDED,
    GROUP_MEMBER_REMOVED,

    // document -- FolderControllerV1
    FOLDER_CREATED,
    FOLDER_UPDATED,
    FOLDER_MOVED,
    FOLDER_DELETED,

    // document -- DocumentControllerV1 (+ download, section 3.4)
    DOCUMENT_CREATED,
    DOCUMENT_UPDATED,
    DOCUMENT_DELETED,
    DOCUMENT_STATUS_CHANGED,
    DOCUMENT_DOWNLOADED,

    // document -- DocumentLockControllerV1
    DOCUMENT_CHECKED_OUT,
    DOCUMENT_CHECKED_IN,
    DOCUMENT_LOCK_RELEASED,
    DOCUMENT_FORCE_UNLOCKED,

    // document -- DocumentVersionControllerV1
    VERSION_CREATED,
    VERSION_RESTORED,

    // access-control -- NodePermissionController + DocumentPermissionController
    PERMISSION_GRANTED,
    PERMISSION_REVOKED,
    PERMISSION_REPLACED,

    // company -- CompanyController
    COMPANY_CREATED,
    COMPANY_UPDATED,

    // registration -- RegistrationController
    COMPANY_REGISTERED,

    // audit -- RetentionPurgeController + LegalHoldController (C-11 ADR-001;
    // the purge execution itself is not a literal -- the run row is the trail)
    RETENTION_PURGE_REQUESTED,
    RETENTION_PURGE_CONFIRMED,
    RETENTION_PURGE_REJECTED,
    LEGAL_HOLD_PLACED,
    LEGAL_HOLD_RELEASED
}
