# H1 — suite count (SPEC B loop 2, C-1)

**Date:** 2026-10-12
**Command:** `mvn clean install -Dintegration.test.skip=false -Pintegration` (run from `backend/`, JDK 21.0.8-zulu)
**Result:** BUILD SUCCESS, exit 0, 3:58 min, whole reactor (48 modules).
**Log:** `harness/h1-suite-VERIFIED.log` (the full Maven output, including `BUILD SUCCESS`).

## Counting method (declared, not assumed)

Sum of the `tests` attribute of every JUnit XML report written by the run:

```
python3 - <<'PY'
import glob, re
def total(pat):
    n=0
    for f in glob.glob(pat, recursive=True):
        m=re.search(r'<testsuite\b[^>]*\btests="(\d+)"', open(f, encoding='utf-8', errors='replace').read())
        if m: n += int(m.group(1))
    return n
surefire = total('**/target/surefire-reports/TEST-*.xml')   # Surefire: **/*Test*.java
failsafe = total('**/target/failsafe-reports/TEST-*.xml')   # Failsafe: **/*IT.java  (-Pintegration)
print(surefire, failsafe, surefire + failsafe)
PY
```

## Numbers

| Suite | Tests | XML files |
|---|---|---|
| Surefire (unit) | 1050 | 112 |
| Failsafe (IT) | 760 | 88 |
| **Total** | **1810** | **200** |

- Failures: **0** · Errors: **0** · Skipped: **0**.
- Failsafe by module: `bootstrap` 758, `metadata/web/internal` 2.

## Reconciliation vs SPEC A (1772)

- SPEC A total: **1772** (`spec_a_evidence_correction`: surefire 1025 + failsafe 747, XML method).
- This run: **1810** = 1050 surefire + 760 failsafe.
- **Delta: +38** vs SPEC A.
- Classes removed: **0** (the suite only grew; every new class is additive).
- Delta vs the review's pre-loop measurement of this same SPEC B tree (1796 = 1044 + 752):
  **+14**, and that is exactly what this loop added:

| New/changed test | Suite | +tests |
|---|---|---|
| `SuspensionSourceChokePointTest` (C-3) | unit | +4 |
| `CompanyUserSuspensionTest` (C-2 `release`) | unit | +2 |
| `SuspensionProvenanceConstraintIT` (C-2) | IT | +5 |
| `GlobalBlockBackfillRollbackIT` (A-4) | IT | +1 |
| `GlobalBlockCascadeIT` (A-2 timestamptz + C-2 remove) | IT | +2 |
| **Total added** | | **+14** |
