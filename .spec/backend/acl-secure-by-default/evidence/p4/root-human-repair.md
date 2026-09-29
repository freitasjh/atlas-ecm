# B4.2 — Human Root Repair Runbook

## Trigger

`FolderServiceImpl.requireReadableRoot` or `DocumentServiceImpl.requireReadableRoot` returns `503 ROOT_REPAIR_REQUIRED` when:

- tenant root is absent;
- root is not closed (`inherit_permissions=true`); or
- root has no valid `MANAGE` grant for an active same-company subject.

Read paths never repair state. `loadOrCreateRoot` and implicit root creation are not valid repair mechanisms.

## Authorization gate

1. Open approved change/incident record containing opaque `company_id`, `root_id`, repair reason, operator actor ID, and approver actor ID. Do not put name, e-mail, token, password, path, or raw payload in record or logs.
2. Freeze ACL and content writes for target company.
3. Require authenticated operator with explicit ACL repair permission plus approval from active same-company administrator. Platform role, support flag, or EVERYONE never authorizes repair.
4. Capture pre-repair snapshot and verify restore procedure. Stop if snapshot/restore is inconsistent.

## Preconditions

- Company is `ACTIVE`.
- Repair actor is authenticated and audited by the deployment runner.
- Creator is an `ACTIVE` `company_user` in target company and linked to an `ACTIVE` application user.
- At least one active same-company administrator exists.
- Root ID, when present, belongs to target company and has `code=ROOT`.
- No ambiguous or retention-sensitive grant state exists. Ambiguous/retention state remains blocked and requires separate authorized review.

## Authorized repair

Run only approved internal maintenance runner. No new controller/API is created.

### Root absent

Invoke existing transactional `RootGrantSeeder.seedRoot(company_id, creator_company_user_id)` in the maintenance transaction. Seeder must:

- create root with `inherit_permissions=false`;
- create root path in same transaction;
- grant `MANAGE` to every active same-company administrator and valid creator;
- set grant origin `ROOT_SEEDER`; and
- create no `EVERYONE` grant.

Rollback entire transaction on any failure. Do not retry with direct SQL or application read traffic.

### Root exists without valid MANAGE

Invoke existing transactional `RootGrantSeeder.seedRoot(company_id, root_id, creator_company_user_id)` from maintenance runner. It closes root and restores valid administrator/creator `MANAGE` grants. It must not delete unrelated manual grants, create `EVERYONE`, or accept cross-company subject.

### Repair rejected

Keep traffic frozen. Classify state as `AMBIGUOUS` or `CONFLICT`, preserve evidence, and escalate. No automatic repair, retry loop, fallback actor, or EVERYONE substitution.

## Audit record

Maintenance runner must append one immutable audit event containing only:

- opaque `company_id`, `root_id`, operator actor ID, approver actor ID;
- change/incident correlation ID;
- action `ROOT_HUMAN_REPAIR` and outcome `SUCCESS`, `REJECTED`, or `FAILED`;
- before/after closed-state and valid-MANAGE count;
- migration/runner version and UTC timestamp.

Audit excludes names, e-mails, tokens, passwords, paths, request payloads, and SQL bind values. Application access-control audit must not be treated as substitute for change-management audit.

## Verification before reopen

1. Re-run tenant-scoped root-state query: root company, `FOLDER`, `ROOT`, `level=MANAGE`, active same-company user or active same-company group, and no `EVERYONE`.
2. Confirm no cross-company grant satisfies readiness.
3. Confirm root is closed and at least one valid `MANAGE` exists.
4. Confirm ordinary member access still requires explicit `READ`; manager readiness does not grant reader access.
5. Run `RootClosedIT` and targeted folder/document ITs.
6. Reopen writes only after all checks pass. Keep snapshot, audit event, and test result linked to correlation ID.

## Rollback

If verification fails, keep traffic frozen and restore pre-repair snapshot under same change record. Do not delete audit evidence. Rollback never creates root or grants through a read request.
