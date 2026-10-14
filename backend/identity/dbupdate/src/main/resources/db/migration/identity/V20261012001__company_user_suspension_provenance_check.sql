-- SPEC B (C-2) — tighten `chk_company_user_suspension_source` from a value-only
-- restriction into the CONJUNCTIVE status <-> provenance invariant.
--
-- What was wrong
-- --------------
-- V20261010001 shipped `CHECK (suspension_source IS NULL OR suspension_source = 'GLOBAL_BLOCK')`.
-- That is only the VALUE restriction. It admits the two states the invariant exists to forbid:
--   * `status = 'SUSPENDED'` with `suspension_source IS NULL` — a suspension with no proven cause;
--   * `status <> 'SUSPENDED'` with `suspension_source = 'GLOBAL_BLOCK'` — provenance that
--     contradicts the status. A future re-instate that returns a row to `ACTIVE` without clearing
--     the column would leave `ACTIVE + GLOBAL_BLOCK`, and the column would start lying.
--
-- What this migration does
-- ------------------------
-- Replaces the constraint (same name, so the existing `pg_constraint` probes and the reviewers'
-- references keep pointing at the guarantee) with the conjunction:
--   (suspension_source IS NULL OR suspension_source = 'GLOBAL_BLOCK')          -- value
--   AND ((status = 'SUSPENDED' AND suspension_source IS NOT NULL)             -- SUSPENDED => cause
--        OR (status <> 'SUSPENDED' AND suspension_source IS NULL))            -- otherwise => no cause
--
-- The name is reused on purpose: a second constraint would be a second source of truth for the
-- same guarantee. `DROP ... IF EXISTS` + `ADD` is idempotent and never edits the applied
-- migration. A row that already violates the conjunction fails the DDL — fail-closed; the
-- migration does not fabricate a provenance (R6) to make itself pass.
--
-- Writers: the only production writer of `SUSPENDED` is `CompanyUserSuspension` (identity/impl),
-- reached via `GlobalBlockCascader`; the only writer that leaves `SUSPENDED` is `remove`, which
-- now clears the column (status REMOVED is not SUSPENDED, so provenance must be NULL). Both are
-- pinned by `SuspensionSourceChokePointTest` and `SuspensionProvenanceConstraintIT`.

ALTER TABLE company_user DROP CONSTRAINT IF EXISTS chk_company_user_suspension_source;

ALTER TABLE company_user
    ADD CONSTRAINT chk_company_user_suspension_source
    CHECK (
        (suspension_source IS NULL OR suspension_source = 'GLOBAL_BLOCK')
        AND (
            (status = 'SUSPENDED' AND suspension_source IS NOT NULL)
            OR (status <> 'SUSPENDED' AND suspension_source IS NULL)
        )
    );
