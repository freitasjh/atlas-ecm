package br.com.fusionlf.ecm.security.impl.permission;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
public class PermissionCatalog {

    private static final Logger log = LoggerFactory.getLogger(PermissionCatalog.class);

    private static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    private static final String PLATFORM_SUPPORT = "PLATFORM_SUPPORT";
    private static final String COMPANY_ADMIN = "COMPANY_ADMIN";
    private static final String COMPANY_MEMBER = "COMPANY_MEMBER";

    private static final Set<String> READ_CODES = Set.of(
            "COMPANY_READ", "USER_READ", "GROUP_READ", "FOLDER_READ", "DOCUMENT_READ", "TYPE_READ");

    private final Map<String, Set<String>> grantsByCode;
    private final String stage;

    public PermissionCatalog(@Value("${atlas.acl.l1.stage:A}") String stage) {
        this.stage = stage == null ? "A" : stage.trim().toUpperCase();
        boolean stageB = "B".equals(this.stage);
        this.grantsByCode = buildCatalog(stageB);
        log.info("ACL L1 stage resolved: property={} stage={}",
                "atlas.acl.l1.stage", stageB ? "B" : "A");
    }

    public String stage() {
        return stage;
    }

    public Set<String> allCodes() {
        return Collections.unmodifiableSet(grantsByCode.keySet());
    }

    public Set<String> codesFor(String role) {
        if (role == null) {
            return Set.of();
        }
        Set<String> codes = new HashSet<>();
        for (Map.Entry<String, Set<String>> entry : grantsByCode.entrySet()) {
            if (entry.getValue().contains(role)) {
                codes.add(entry.getKey());
            }
        }
        return Collections.unmodifiableSet(codes);
    }

    public boolean isKnownCode(String code) {
        return code != null && grantsByCode.containsKey(code);
    }

    public boolean grantsRole(String code, String role) {
        if (code == null || role == null) {
            return false;
        }
        Set<String> roles = grantsByCode.get(code);
        return roles != null && roles.contains(role);
    }

    public boolean grantsAny(String code, Collection<String> roles) {
        if (code == null || roles == null || roles.isEmpty()) {
            return false;
        }
        Set<String> allowed = grantsByCode.get(code);
        if (allowed == null || allowed.isEmpty()) {
            return false;
        }
        for (String role : roles) {
            if (role != null && allowed.contains(role)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Set<String>> buildCatalog(boolean stageB) {
        Map<String, Set<String>> catalog = new HashMap<>();
        Set<String> all = Set.of(PLATFORM_ADMIN, COMPANY_ADMIN);
        Set<String> read = Set.of(PLATFORM_ADMIN, PLATFORM_SUPPORT, COMPANY_ADMIN, COMPANY_MEMBER);
        Set<String> adminOnly = Set.of(PLATFORM_ADMIN);

        catalog.put("COMPANY_READ", read);
        catalog.put("COMPANY_WRITE", all);
        catalog.put("COMPANY_SUSPEND", adminOnly);
        catalog.put("USER_READ", read);
        catalog.put("USER_WRITE", all);
        catalog.put("USER_BLOCK", all);
        // app_user is a GLOBAL row (tenancy lives in company_user), so a global block reaches
        // every tenant the person belongs to. A COMPANY_ADMIN must not hold this: granting it
        // to `all` let a tenant admin block globally an app_user that only had a membership in
        // another tenant. USER_BLOCK above keeps its grant for the tenant-scoped
        // company-users block/unblock pair.
        catalog.put("USER_BLOCK_GLOBAL", adminOnly);
        // Creating an app_user is the same operation by nature: the row it writes belongs to NO
        // tenant, so a COMPANY_ADMIN of X used to mint global rows that X can neither see (the
        // read filter is scoped) nor manage (the membership endpoints need a membership) — an
        // orphan with PII, measured at HTTP 201 with zero company_user rows. The tenant-scoped
        // way to add a person is `POST /internal/company-users` and `/invite`, both of which
        // stay with `all`. USER_WRITE above keeps its grant, because the tenant-scoped rename
        // (`PUT /internal/company-users/{id}`) and the in-tenant `username` write
        // (`PUT /internal/users/{id}`) genuinely belong to a tenant administrator.
        catalog.put("USER_CREATE_GLOBAL", adminOnly);
        catalog.put("USER_INVITE", all);
        catalog.put("GROUP_READ", read);
        catalog.put("GROUP_WRITE", all);
        catalog.put("GROUP_DELETE", all);
        catalog.put("GROUP_BLOCK", all);
        catalog.put("GROUP_MANAGE_MEMBERS", all);
        catalog.put("FOLDER_READ", read);
        catalog.put("FOLDER_WRITE", stageB ? withMember(all) : all);
        catalog.put("FOLDER_MOVE", stageB ? withMember(all) : all);
        catalog.put("FOLDER_DELETE", all);
        catalog.put("DOCUMENT_READ", read);
        catalog.put("DOCUMENT_WRITE", stageB ? withMember(all) : all);
        catalog.put("DOCUMENT_DELETE", all);
        catalog.put("DOCUMENT_PUBLISH", all);
        catalog.put("DOCUMENT_VERSION_RESTORE", all);
        catalog.put("TYPE_READ", read);
        catalog.put("TYPE_WRITE", all);
        catalog.put("TYPE_BLOCK", all);
        catalog.put("TYPE_DELETE", all);
        // C-10 COV-010 (ADR-002 section 3.6): AUDIT_READ. Tenant-admin grants AUDIT_READ
        // (PLATFORM_ADMIN too, via `all`); COMPANY_MEMBER and PLATFORM_SUPPORT never hold
        // it, so the trail is read with least privilege and without a platform back door.
        catalog.put("AUDIT_READ", all);
        // C-11 ADR-001 section 3: RETENTION_PURGE is the 29th code in the sequential catalog.
        // Tenant-admin grants RETENTION_PURGE
        // (PLATFORM_ADMIN too, via `all`); COMPANY_MEMBER and PLATFORM_SUPPORT never hold
        // it, so the destructive purge endpoint stays with tenant administrators.
        catalog.put("RETENTION_PURGE", all);
        // C-11 ADR-002 (R2): USER_ERASE is the 30th code, sequential after RETENTION_PURGE.
        // app_user is a GLOBAL row (no tenant_id), so erasure cannot be delegated to a tenant
        // administrator: adminOnly = {PLATFORM_ADMIN}. A COMPANY_ADMIN gets 403 by code,
        // never a 404 by tenant.
        catalog.put("USER_ERASE", adminOnly);
        return catalog;
    }

    private static Set<String> withMember(Set<String> roles) {
        Set<String> extended = new HashSet<>(roles);
        extended.add(COMPANY_MEMBER);
        return Collections.unmodifiableSet(extended);
    }
}
