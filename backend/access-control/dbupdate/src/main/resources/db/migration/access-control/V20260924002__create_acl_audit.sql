-- B1.2 ACL-AUDIT: durable aggregate + subject-level audit contract.
-- Flyway executes PostgreSQL migrations transactionally. Re-running this file is safe.
CREATE TABLE IF NOT EXISTS acl_audit_operation (
    operation_id UUID NOT NULL DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    actor_company_user_id UUID NOT NULL,
    resource_type VARCHAR(16) NOT NULL,
    resource_id UUID NOT NULL,
    action VARCHAR(32) NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    correlation_id UUID NOT NULL,
    confirm_public_exposure BOOLEAN NOT NULL DEFAULT FALSE,
    payload_hash CHAR(64) NOT NULL,
    error_code VARCHAR(100),
    idempotency_key VARCHAR(255) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    retention_until TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '7 years'),
    CONSTRAINT fk_acl_audit_operation_company FOREIGN KEY (company_id)
        REFERENCES company (id) ON DELETE RESTRICT,
    CONSTRAINT pk_acl_audit_operation PRIMARY KEY (operation_id),
    CONSTRAINT uq_acl_audit_operation_operation_company UNIQUE (operation_id, company_id),
    CONSTRAINT uq_acl_audit_operation_company_idempotency UNIQUE (company_id, idempotency_key),
    CONSTRAINT chk_acl_audit_operation_action CHECK (
        action IN ('GRANT_REPLACE', 'GRANT_INHERITANCE', 'GRANT_DELETE', 'REVOCATION', 'MOVE_RESET')
    ),
    CONSTRAINT chk_acl_audit_operation_outcome CHECK (
        outcome IN ('SUCCESS', 'REJECTED', 'FAILED')
    ),
    CONSTRAINT chk_acl_audit_operation_resource_type CHECK (
        resource_type IN ('FOLDER', 'DOCUMENT')
    ),
    CONSTRAINT chk_acl_audit_operation_idempotency_key CHECK (
        BTRIM(idempotency_key) <> ''
    ),
    CONSTRAINT chk_acl_audit_operation_request_fingerprint CHECK (
        request_fingerprint ~ '^[a-f0-9]{64}$'
    ),
    CONSTRAINT chk_acl_audit_operation_payload_hash CHECK (
        payload_hash ~ '^[a-f0-9]{64}$'
    ),
    CONSTRAINT chk_acl_audit_operation_confirm_public_exposure CHECK (
        NOT confirm_public_exposure
        OR (action = 'GRANT_REPLACE' AND outcome = 'SUCCESS')
    ),
    CONSTRAINT chk_acl_audit_operation_error_code CHECK (
        (outcome = 'SUCCESS' AND error_code IS NULL)
        OR (outcome IN ('REJECTED', 'FAILED') AND error_code ~ '^[A-Z][A-Z0-9_]{0,99}$')
    ),
    CONSTRAINT chk_acl_audit_operation_retention_until CHECK (
        retention_until = occurred_at + INTERVAL '7 years'
    )
);

CREATE TABLE IF NOT EXISTS acl_audit_event (
    event_id UUID NOT NULL DEFAULT gen_random_uuid(),
    operation_id UUID NOT NULL,
    company_id UUID NOT NULL,
    event_action VARCHAR(32) NOT NULL,
    subject_type VARCHAR(32) NOT NULL,
    subject_id UUID,
    previous_level SMALLINT,
    new_level SMALLINT,
    outcome VARCHAR(16) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    subject_metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    retention_until TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '7 years'),
    CONSTRAINT pk_acl_audit_event PRIMARY KEY (event_id),
    CONSTRAINT fk_acl_audit_event_operation_company FOREIGN KEY (operation_id, company_id)
        REFERENCES acl_audit_operation (operation_id, company_id) ON DELETE RESTRICT,
    CONSTRAINT chk_acl_audit_event_event_action CHECK (
        event_action IN (
            'GRANT_ADDED', 'GRANT_UPDATED', 'GRANT_REMOVED',
            'EVERYONE_EXPOSE', 'EVERYONE_REVOKE', 'UNKNOWN'
        )
    ),
    CONSTRAINT chk_acl_audit_event_outcome CHECK (
        outcome IN ('SUCCESS', 'REJECTED', 'FAILED')
    ),
    CONSTRAINT chk_acl_audit_event_subject_type CHECK (
        subject_type IN ('COMPANY_USER', 'ORGANIZATION_GROUP', 'EVERYONE', 'UNKNOWN')
    ),
    CONSTRAINT chk_acl_audit_event_subject_id CHECK (
        (subject_type IN ('COMPANY_USER', 'ORGANIZATION_GROUP') AND subject_id IS NOT NULL)
        OR (subject_type IN ('EVERYONE', 'UNKNOWN') AND subject_id IS NULL)
    ),
    CONSTRAINT chk_acl_audit_event_levels CHECK (
        (previous_level IS NULL OR previous_level BETWEEN 1 AND 4)
        AND (new_level IS NULL OR new_level BETWEEN 1 AND 4)
    ),
    CONSTRAINT chk_acl_audit_event_subject_action CHECK (
        (subject_type IN ('COMPANY_USER', 'ORGANIZATION_GROUP')
            AND event_action IN ('GRANT_ADDED', 'GRANT_UPDATED', 'GRANT_REMOVED'))
        OR (subject_type = 'EVERYONE'
            AND event_action IN ('EVERYONE_EXPOSE', 'EVERYONE_REVOKE'))
        OR (subject_type = 'UNKNOWN' AND event_action = 'UNKNOWN')
    ),
    CONSTRAINT chk_acl_audit_event_unknown CHECK (
        CASE
            WHEN event_action = 'UNKNOWN' THEN
                subject_type = 'UNKNOWN'
                AND outcome = 'REJECTED'
                AND previous_level IS NULL
                AND new_level IS NULL
            ELSE
                subject_type <> 'UNKNOWN'
        END
    ),
    CONSTRAINT chk_acl_audit_event_subject_metadata CHECK (
        jsonb_typeof(subject_metadata) = 'object'
        AND NOT subject_metadata ?| ARRAY[
            'email', 'name', 'path', 'password', 'secret', 'token', 'payload'
        ]
    ),
    CONSTRAINT chk_acl_audit_event_retention_until CHECK (
        retention_until = occurred_at + INTERVAL '7 years'
    )
);

CREATE INDEX IF NOT EXISTS idx_acl_audit_operation_company_occurred
    ON acl_audit_operation (company_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_operation_company_resource_occurred
    ON acl_audit_operation (company_id, resource_type, resource_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_operation_company_outcome_occurred
    ON acl_audit_operation (company_id, outcome, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_operation_retention_until
    ON acl_audit_operation (retention_until);

CREATE INDEX IF NOT EXISTS idx_acl_audit_event_company_subject_occurred
    ON acl_audit_event (company_id, subject_type, subject_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_event_operation_occurred
    ON acl_audit_event (operation_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_event_company_outcome_occurred
    ON acl_audit_event (company_id, outcome, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_acl_audit_event_retention_until
    ON acl_audit_event (retention_until);
