-- B2.1 DOC-ROOT: normalize physical document roots to closed inheritance.
-- Flyway executes PostgreSQL migrations transactionally. Locks keep the MANAGE
-- preflight and folder update atomic with concurrent ACL/data writes.
SET LOCAL lock_timeout = '10s';
LOCK TABLE folders IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE node_grant IN SHARE MODE;
LOCK TABLE node_grant_seed_manifest IN SHARE MODE;

DO $doc_root$
DECLARE
    roots_without_manage BIGINT;
    roots_with_ambiguous_manifest BIGINT;
BEGIN
    SELECT COUNT(*)
    INTO roots_without_manage
    FROM folders root
    WHERE root.code = 'ROOT'
      AND NOT EXISTS (
          SELECT 1
          FROM node_grant node_permission
          WHERE node_permission.company_id = root.company_id
            AND node_permission.resource_type = 'FOLDER'
            AND node_permission.resource_id = root.id
            AND node_permission.level = 4
            AND (
                (
                    node_permission.subject_user_id IS NOT NULL
                    AND EXISTS (
                        SELECT 1
                        FROM company_user member
                        WHERE member.id = node_permission.subject_user_id
                          AND member.company_id = root.company_id
                          AND member.status = 'ACTIVE'
                    )
                )
                OR (
                    node_permission.subject_group_id IS NOT NULL
                    AND EXISTS (
                        SELECT 1
                        FROM organization_group permission_group
                        WHERE permission_group.id = node_permission.subject_group_id
                          AND permission_group.company_id = root.company_id
                          AND permission_group.status = 'ACTIVE'
                    )
                )
            )
      );

    IF roots_without_manage > 0 THEN
        RAISE EXCEPTION
            'DOC_ROOT_PREFLIGHT_FAILED: % root(s) lack verifiable same-company MANAGE',
            roots_without_manage;
    END IF;

    SELECT COUNT(*)
    INTO roots_with_ambiguous_manifest
    FROM folders root
    WHERE root.code = 'ROOT'
      AND EXISTS (
          SELECT 1
          FROM node_grant_seed_manifest manifest
          WHERE manifest.company_id = root.company_id
            AND manifest.resource_type = 'FOLDER'
            AND manifest.resource_id = root.id
            AND manifest.state = 'AMBIGUOUS'
      );

    IF roots_with_ambiguous_manifest > 0 THEN
        RAISE EXCEPTION
            'DOC_ROOT_PREFLIGHT_FAILED: % root(s) have AMBIGUOUS grant evidence',
            roots_with_ambiguous_manifest;
    END IF;
END
$doc_root$;

UPDATE folders
SET inherit_permissions = FALSE,
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'ROOT'
  AND inherit_permissions IS DISTINCT FROM FALSE;
