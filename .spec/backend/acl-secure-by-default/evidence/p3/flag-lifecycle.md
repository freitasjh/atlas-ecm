# B3.3 — Flag Lifecycle & Removal Governance

> **Status:** PASS
> **Date:** 2026-09-25
> **Author:** security-engineer
> **Depends on:** B3.2 PASS/APPROVED

---

## 1. Flag Inventory

| Property | Value |
|----------|-------|
| **Flag name** | `atlas.acl.enforcement.enabled` |
| **Env override** | `ATLAS_ACL_ENFORCEMENT_ENABLED` |
| **Default** | `true` |
| **Production value** | `true` |
| **Type** | Boolean |
| **Behavior when false** | fail-closed: readiness DOWN, `require()` throws 503, all ACL callers denied |
| **Behavior when missing** | fail-closed: readiness DOWN (environment property null → `isReady()` returns false) |
| **Behavior when invalid** | fail-closed: readiness DOWN (`isStrictBoolean` rejects non-boolean) |

## 2. References in Code (Inventory)

### 2.1 Production code (read-only — NOT modified in B3.3)

| File | Line | Usage |
|------|------|-------|
| `bootstrap/.../application.properties` | 27 | `atlas.acl.enforcement.enabled=${ATLAS_ACL_ENFORCEMENT_ENABLED:true}` |
| `access-control/impl/.../AclEnforcementProperties.java` | 12 | `private boolean enabled = true` (field default) |
| `access-control/impl/.../AclReadinessHealthIndicator.java` | 11,37-48 | Reads env property, strict boolean check, divergence guard |
| `access-control/impl/.../NodePermissionServiceImpl.java` | 49,209-213 | `@Value("${atlas.acl.enforcement.enabled:true}")`, `requireEnforcementAvailable()` |
| `document/impl/.../FolderServiceImpl.java` | 92 | `@Value("${atlas.acl.enforcement.enabled:true}")` |
| `document/impl/.../DocumentServiceImpl.java` | 103 | `@Value("${atlas.acl.enforcement.enabled:true}")` |
| `document/impl/.../DocumentVersionServiceImpl.java` | 82 | `@Value("${atlas.acl.enforcement.enabled:true}")` |

### 2.2 Test code (coverage inventory)

| File | Level | Scenarios |
|------|-------|-----------|
| `AclRolloutReadinessIT.java` (NEW) | IT | true→UP (3 tests), secrets not exposed, D4 gate |
| `AclDefaultDenyIT.java` | IT | true→UP, readiness endpoint, no secrets in details |
| `AclEnforcementPropertiesTest.java` | Unit | true/false/missing/invalid binding (4 tests) |
| `AclReadinessHealthIndicatorTest.java` | Unit | true→UP, false→DOWN, missing→DOWN, invalid→DOWN, divergence→DOWN (5 tests) |

### 2.3 Spec/doc references

| File | Context |
|------|---------|
| `access-control/SPEC.md:604` | Flag semantics in permission gate table |
| `access-control/PLAN.md:70` | Lifecycle: default true, false = fail-closed, removal post-D4 |
| `access-control/TASKS.md:785-788` | BE-34: flag creation task |
| `acl-secure-by-default/SPEC.md:79` | Default true, false/missing/invalid = deny |
| `acl-secure-by-default/PLAN.md:70` | Removal = separate change after D4 |

## 3. False-Positive Branch Audit

### 3.1 `NodePermissionServiceImpl.requireEnforcementAvailable()`

```java
private void requireEnforcementAvailable() {
    if (!enforcementEnabled || repository == null || inheritanceReader == null) {
        throw unavailable("ACL authorization is unavailable");
    }
}
```

**Verdict:** `enforcementEnabled` is set once at construction via `@Value`. If `false`, the method throws immediately — no permissive branch exists. Called by `resolve()`, `require()`, `resolveBatch()`.

### 3.2 `AclReadinessHealthIndicator.isReady()`

```java
public boolean isReady() {
    try {
        String configuredValue = environment.getProperty(CONFIGURATION_PROPERTY);
        if (!isStrictBoolean(configuredValue) || !properties.isEnabled()) {
            return false;
        }
        String environmentOverride = environment.getProperty(ENVIRONMENT_OVERRIDE);
        return environmentOverride == null
                || isStrictBoolean(environmentOverride)
                && Boolean.parseBoolean(environmentOverride) == properties.isEnabled();
    } catch (RuntimeException exception) {
        return false;
    }
}
```

**Verdict:** `false` → returns false. `missing` → `isStrictBoolean(null)` = false → returns false. `invalid` → `isStrictBoolean("not-a-boolean")` = false → returns false. `divergence` → `Boolean.parseBoolean(envOverride) != properties.isEnabled()` → returns false. Exception → returns false. No false-permissive path.

### 3.3 `@Value` default in services

All four services (`NodePermissionServiceImpl`, `FolderServiceImpl`, `DocumentServiceImpl`, `DocumentVersionServiceImpl`) use:
```java
@Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled
```

**Verdict:** Default is `true`. If property is missing from `application.properties`, Spring resolves `true`. The readiness indicator independently checks the environment and returns DOWN if the property is absent — so even though the service bean resolves `true`, the health check blocks traffic. No bypass.

## 4. Removal Conditions (Pre-D4 → Post-D4)

| Phase | Flag state | Readiness | Access |
|-------|-----------|-----------|--------|
| **P3 (current)** | `true` | UP | ACL enforced |
| **P4** | `true` | UP | ACL enforced |
| **D4 pre-check** | `true` | UP | ACL enforced |
| **D4 green** | `true` | UP | ACL enforced |
| **Post-D4 (separate PR)** | REMOVED | UP (default=true) | ACL enforced |

### 4.1 Prerequisites for flag removal (D4 green checklist)

- [ ] `mvn clean install -Dintegration.test.skip=false -Pintegration` → 0 failures
- [ ] `AclRolloutReadinessIT` TC-01 passes (readiness UP with flag=true)
- [ ] `AclDefaultDenyIT` passes (enforcement active)
- [ ] `NodePermissionIT` 15/15 passes
- [ ] `DocumentPermissionIT` passes
- [ ] `AclMigrationReversalIT` 16/16 passes
- [ ] `DocumentRootMigrationIT` 5/5 passes
- [ ] Flyway 23/23 clean
- [ ] E2E H3 greenfield completed (12 steps + ACL flow)
- [ ] Security review: zero critical/attention findings
- [ ] Code review: APPROVED
- [ ] All `@Value("${atlas.acl.enforcement.enabled:true}")` → removed
- [ ] `AclEnforcementProperties` class removed
- [ ] `AclReadinessHealthIndicator` class removed
- [ ] Health endpoint no longer references `aclReadiness`
- [ ] `application.properties`: flag line removed

### 4.2 Removal procedure (post-D4, separate PR only)

1. Remove `atlas.acl.enforcement.enabled` from `application.properties`
2. Remove `ATLAS_ACL_ENFORCEMENT_ENABLED` env override
3. Remove `@Value` injection from all four service constructors
4. Remove `AclEnforcementProperties` class
5. Remove `AclReadinessHealthIndicator` class
6. Remove `aclReadiness` from health group config
7. Remove `AclRolloutReadinessIT` (no longer relevant)
8. Update `AclDefaultDenyIT` to not reference readiness indicator
9. Run full suite: `mvn clean install -Dintegration.test.skip=false -Pintegration`
10. Code review + security review
11. Deploy with monitoring

### 4.3 Anti-removal guard

The flag removal is **only permitted** as a **separate, reviewable PR** after D4 is green. No automatic removal, no cron, no CI step. Manual governance gate enforced by:

1. `AclRolloutReadinessIT.TC-06` — fails if flag removed prematurely
2. Code review gate — reviewer verifies D4 green before approving
3. Security review gate — security-engineer confirms zero bypass paths

## 5. Security Review Checklist

| # | Check | Status | Notes |
|---|-------|--------|-------|
| S1 | No false-permissive branch in `require()` | ✅ | `enforcementEnabled` → throw on false |
| S2 | No bypass for platform users (ADR-015) | ✅ | `requireTenantScope` + `requireTarget` always execute |
| S3 | No secrets in health details | ✅ | Only `aclEnforcement: ENABLED/NOT_READY` |
| S4 | No PII in logs | ✅ | Only `type` + `resourceId` in warn logs |
| S5 | `@Value` default is `true` (fail-closed) | ✅ | All four services default to true |
| S6 | Environment divergence detected | ✅ | `AclReadinessHealthIndicator.isReady()` checks |
| S7 | Invalid values rejected | ✅ | `isStrictBoolean` rejects non-boolean |
| S8 | Missing property → fail-closed | ✅ | `environment.getProperty()` returns null → DOWN |
| S9 | Flag not in Swagger/actuator exposure | ✅ | Only `health` endpoint exposed |
| S10 | No hardcoded secrets in flag path | ✅ | All via env vars or defaults |

## 6. Validation Results

| Check | Result | Details |
|-------|--------|---------|
| H1 full suite | ✅ PASS | 338 IT + unit = 0 failures, 0 errors, 0 skips |
| SchemaAlignment | ✅ PASS | 5/5 |
| Flyway | ✅ PASS | 23/23 validated and applied |
| Focused readiness tests | ✅ PASS | 15/15 (5 AclRolloutReadinessIT + 1 AclDefaultDenyIT + 4 AclEnforcementPropertiesTest + 5 AclReadinessHealthIndicatorTest) |
| Git diff | ✅ CLEAN | Only 2 new files (test + evidence); no production code modified |
| Security search | ✅ CLEAN | No false-permissive branches; no secrets/PII in ACL code |
| Main DB | ✅ UNTOUCHED | Testcontainers only |
| Ports 8080/5173 | ✅ FREE | No orphaned processes |

## 7. Evidence Files

| File | Description |
|------|-------------|
| `AclRolloutReadinessIT.java` | Flag lifecycle integration tests (TC-01, TC-01b, TC-01c, TC-01d, TC-06) |
| `AclDefaultDenyIT.java` | Enforcement active tests (existing, B3.2) |
| `AclEnforcementPropertiesTest.java` | Properties binding unit tests (existing) |
| `AclReadinessHealthIndicatorTest.java` | Health indicator unit tests (existing, covers false/missing/invalid/divergence) |
| `application.properties:27` | Flag definition (read-only, not modified) |
