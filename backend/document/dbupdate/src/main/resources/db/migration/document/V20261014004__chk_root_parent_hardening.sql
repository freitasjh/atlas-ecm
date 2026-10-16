-- M4 (F-01 / SEC-05 / ADR-022 rev.3, INV-B1-7) — harden chk_root_parent to
-- (code='ROOT' AND parent_id IS NULL) OR (code<>'ROOT' AND parent_id IS NOT NULL).
--
-- Why DROP + ADD and not a guarded ADD
-- ------------------------------------
-- chk_root_parent ALREADY exists (V20260910005) with a looser predicate
-- (... OR code='CUSTOM'), so a "ADD CONSTRAINT IF NOT EXISTS" guard would be a no-op and the
-- hardening would silently not happen (PostgreSQL has no ADD CONSTRAINT IF NOT EXISTS for a CHECK).
-- The repo's established form (V20260924001) is a DO block over pg_constraint + DROP + ADD.
--
-- Pre-check fail-high: the new predicate closes the "second root" / "orphan CUSTOM" holes. Existing
-- data that violates it (a CUSTOM with no parent, or a ROOT with a parent) aborts the migration
-- naming the tenants, before the ADD CONSTRAINT, so a broken database is fixed by hand instead of
-- being masked.

-- 1. Name the offenders (bounded) so a failure is actionable.
DO $precheck$
DECLARE
    offender RECORD;
BEGIN
    FOR offender IN
        SELECT f.company_id, c.slug, f.id, f.code, f.parent_id
        FROM folders f
        JOIN company c ON c.id = f.company_id
        WHERE (f.code = 'ROOT' AND f.parent_id IS NOT NULL)
           OR (f.code <> 'ROOT' AND f.parent_id IS NULL)
        ORDER BY c.slug
        LIMIT 50
    LOOP
        RAISE NOTICE
            'chk_root_parent_offender company_id=% slug=% folder_id=% code=% parent_id=%',
            offender.company_id, offender.slug, offender.id, offender.code, offender.parent_id;
    END LOOP;
END
$precheck$;

-- 2. Fail-high when anything violates the new predicate, naming the offending tenants.
DO $failhigh$
DECLARE
    total BIGINT;
    companies TEXT;
BEGIN
    SELECT COUNT(*)
    INTO total
    FROM folders f
    WHERE (f.code = 'ROOT' AND f.parent_id IS NOT NULL)
       OR (f.code <> 'ROOT' AND f.parent_id IS NULL);

    IF total > 0 THEN
        SELECT string_agg(DISTINCT company_id::text, ', ')
        INTO companies
        FROM folders f
        WHERE (f.code = 'ROOT' AND f.parent_id IS NOT NULL)
           OR (f.code <> 'ROOT' AND f.parent_id IS NULL);

        RAISE EXCEPTION
            'CHK_ROOT_PARENT_HARDENING_FAILED: % folder(s) violate (code = ROOT <=> parent_id IS NULL); companies: %',
            total, companies;
    END IF;
END
$failhigh$;

-- 3. DROP + ADD — the name already exists with the looser predicate.
DO $dropadd$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_root_parent'
          AND conrelid = 'folders'::regclass
    ) THEN
        ALTER TABLE folders DROP CONSTRAINT chk_root_parent;
    END IF;
END
$dropadd$;

ALTER TABLE folders ADD CONSTRAINT chk_root_parent
    CHECK ((code = 'ROOT' AND parent_id IS NULL) OR (code <> 'ROOT' AND parent_id IS NOT NULL));
