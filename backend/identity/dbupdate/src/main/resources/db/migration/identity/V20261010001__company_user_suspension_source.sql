-- SPEC B — provenance of the global-block cascade on `company_user`.
--
-- What this migration does
-- ------------------------
-- Adds `suspension_source` to `company_user`: the reason a membership reads `SUSPENDED`.
-- The only value ever written is `GLOBAL_BLOCK`, and only together with an effective
-- `ACTIVE -> SUSPENDED` transition performed by the single choke point
-- `CompanyUserSuspension` (identity/impl), reached through `GlobalBlockCascader`.
--
-- WHY NULLABLE (fail-closed, not fail-open)
-- -----------------------------------------
-- Rows suspended before SPEC B — and any row whose provenance is genuinely unknown — keep
-- `NULL`, which means *unknown*. Every reader in the system denies on
-- `status <> 'ACTIVE'` without consulting this column (`AclMembershipStatusProvider`,
-- login, tenant guards), so an unknown provenance can never widen access: absence denies.
-- Backfilling `NULL` with a guessed value would *fabricate* provenance, which is exactly
-- what the choke point forbids — hence no data migration here, only the column.
--
-- The CHECK admits no other non-null value: a second provenance source is a defect, and the
-- database rejects it before any code review needs to.
--
-- Idempotent: `ADD COLUMN IF NOT EXISTS` + constraint guarded by a `pg_constraint` probe.

ALTER TABLE company_user ADD COLUMN IF NOT EXISTS suspension_source VARCHAR(32);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'company_user'::regclass
          AND conname = 'chk_company_user_suspension_source'
    ) THEN
        ALTER TABLE company_user
            ADD CONSTRAINT chk_company_user_suspension_source
            CHECK (suspension_source IS NULL OR suspension_source = 'GLOBAL_BLOCK');
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_company_user_suspension_source
    ON company_user (suspension_source) WHERE suspension_source IS NOT NULL;
