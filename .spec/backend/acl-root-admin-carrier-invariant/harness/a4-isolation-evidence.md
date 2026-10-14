# A-4 — R4 cross-company isolation: evidence (re-review follow-up)

**Demand:** `acl-root-admin-carrier-invariant` (SPEC B) · **Item:** A-4 (re-review)
**Agent:** developer-engineer · **Date:** 2026-10-12 · **Baseline gitSha:** `35281d8`
**Contract:** `.spec/backend/acl-root-admin-carrier-invariant/SPEC-B.md` — R4 (atomic per company; cursor only advances over a committed company), N6 (no half-suspended company).

## Decision: option (b) — a second scenario, 2 companies

Option (a) (rewrite the docstring only) was rejected because R4 *is* deterministically provable
once two companies share one batch. The single-company `GlobalBlockBackfillRollbackIT` proves
**N6 only** and its docstring was corrected to say so (it no longer claims independence).

`GlobalBlockBackfillCompanyIsolationIT` runs **two** companies in one `applyNextChunk(null, 2)`:

- `COMPANY_OK` (`…0001`, lower id → processed first, healthy) commits its suspension in its own
  `REQUIRES_NEW` boundary.
- `COMPANY_FAIL` (`…0002`, higher id → processed second) is refused by a DB trigger on
  `identity_global_block_audit` keyed on `NEW.company_id = COMPANY_FAIL`.

Why two companies and this ordering: with one company, `REQUIRES_NEW` and `REQUIRED` produce the
same observable output, so a propagation mutation stays green (that is exactly what the re-review
found). Only when a healthy company commits **before** a failing one does the propagation become
observable.

Assertions (all read from the database, never from a mock):
1. batch throws `DomainException` — the failure surfaces (not swallowed);
2. `COMPANY_OK` membership `SUSPENDED` + `GLOBAL_BLOCK` + exactly 1 audit — **R4**: the healthy
   company's commit is independent of the other company's rollback;
3. `COMPANY_FAIL` membership `ACTIVE`, provenance NULL, 0 audit — **N6** for the failing company;
4. `dryRun` still reports 1 company / 1 membership — the cursor cannot have passed the failure;
5. control: after the injection is removed, a resume processes only the retried company
   (`processedCompanies=1`, `suspendedMemberships=1`, `done=true`), the committed company's audit
   count stays 1 (no re-suspension, no duplicate audit).

## RED proofs (mutations reverted; logs versioned)

| Proof | Mutation | Result |
|---|---|---|
| propagation | `GlobalBlockBackfillChunk.applyCompany` `REQUIRES_NEW` → `REQUIRED` | RED — `[…healthy company…] expected: "SUSPENDED" but was: "ACTIVE"` → `harness/mutation-a4-required-RED.log` |
| cursor | `GlobalBlockBackfillServiceImpl.applyNextChunk` loop swallows the per-company failure and advances the cursor | RED — `Expecting code to raise a throwable` → `harness/mutation-a4-cursor-swallow-RED.log` |

Both mutations were reverted; the production files are byte-identical to the pre-proof state
(`REQUIRES_NEW` restored; the loop body restored to `suspended += chunk.applyCompany(companyId); cursor = companyId;`).

**Build-order note:** `bootstrap` resolves `identity/impl` from the local Maven repository, so the
mutations were proved with `mvn install -pl identity/impl -am -DskipTests` before each `verify`.
Without the install, the mutation is invisible to the IT (first attempt stayed green for that
reason) — the RED only counts against a rebuilt artifact.

## H1 — full suite

- Command: `mvn clean install -Dintegration.test.skip=false -Pintegration` (run from `backend/`, JDK 21.0.8-zulu)
- Result: ✅ BUILD SUCCESS, exit 0, 3:17 min, whole reactor (48 modules)
- **Method (declared):** sum of the `tests` attribute of every JUnit XML report (Surefire + Failsafe), same as `h1-count-VERIFIED.md`.
- Counts: **surefire 1050 / 112 XML · failsafe 761 / 89 XML · total 1811 / 201 XML**
  - Failures 0 · Errors 0 · Skipped 0.
- Delta vs loop 2 (`1810 = 1050 + 760`): **+1 IT** = the new `GlobalBlockBackfillCompanyIsolationIT`.
  The docstring fix on `GlobalBlockBackfillRollbackIT` adds no test.
- Log: `harness/a4-suite-VERIFIED.log` (includes `BUILD SUCCESS`).
- Per-class XML: `GlobalBlockBackfillCompanyIsolationIT tests="1" errors="0" skipped="0" failures="0"`;
  `GlobalBlockBackfillRollbackIT tests="1" errors="0" skipped="0" failures="0"`.
