-- C-11 / ADR-002 (LG-001): app_user status CHECK now admits 'ERASED' (LGPD tombstone).
-- Flyway version namespace is GLOBAL (one flyway_schema_history across all 8 locations):
-- V20261218001 is the ADR-001 audit migration, so 002 is the next free version (never reuse 001).
-- The Java enum lives in identity/api (UserStatus.ERASED) and ships together with this migration.
-- CHECK proof is LgpdErasureIT (later task): it asserts 'ERASED' on pg_get_constraintdef and
-- reads the row via the enum. SchemaAlignmentTest is NOT the CHECK proof (SPEC §9, D-I).
-- Idempotent: skips entirely when ck_app_user_status already exists. No row is rewritten or
-- backfilled; no other DDL. Discovery is name-first ('app_user_status_check', the inline CHECK
-- of V20260903002:14) with textual fallback (D-K); the replacement constraint is always named.

DO $$
DECLARE v_constr text;
BEGIN
  -- Idempotence: if ck_app_user_status already exists, do nothing.
  IF NOT EXISTS (SELECT 1 FROM pg_constraint
                  WHERE conname = 'ck_app_user_status'
                    AND conrelid = 'app_user'::regclass) THEN
    -- D-K: 1) name first (the inline CHECK of V20260903002 is app_user_status_check).
    SELECT conname INTO v_constr FROM pg_constraint
     WHERE conrelid = 'app_user'::regclass AND contype = 'c'
       AND conname = 'app_user_status_check';
    -- D-K: 2) fallback by textual definition.
    IF v_constr IS NULL THEN
      SELECT conname INTO v_constr FROM pg_constraint
       WHERE conrelid = 'app_user'::regclass AND contype = 'c'
         AND pg_get_constraintdef(oid) LIKE '%status IN%';
    END IF;
    IF v_constr IS NOT NULL THEN
      EXECUTE 'ALTER TABLE app_user DROP CONSTRAINT ' || quote_ident(v_constr);
    END IF;
    ALTER TABLE app_user ADD CONSTRAINT ck_app_user_status
      CHECK (status IN ('ACTIVE','INVITED','BLOCKED_GLOBAL','ERASED'));
  END IF;
END $$;
