package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionCatalogTest {

    private static final Set<String> ALL_CODES = Set.of(
            "COMPANY_READ", "COMPANY_WRITE", "COMPANY_SUSPEND",
            "USER_READ", "USER_WRITE", "USER_BLOCK", "USER_BLOCK_GLOBAL",
            // acl-global-row-scope (A-3): creating a membership-less app_user is global by nature
            "USER_CREATE_GLOBAL", "USER_INVITE",
            "GROUP_READ", "GROUP_WRITE", "GROUP_DELETE", "GROUP_BLOCK", "GROUP_MANAGE_MEMBERS",
            "FOLDER_READ", "FOLDER_WRITE", "FOLDER_MOVE", "FOLDER_DELETE",
            "DOCUMENT_READ", "DOCUMENT_WRITE", "DOCUMENT_DELETE", "DOCUMENT_PUBLISH",
            "DOCUMENT_VERSION_RESTORE",
            "TYPE_READ", "TYPE_WRITE", "TYPE_BLOCK", "TYPE_DELETE",
            // C-10 COV-010 (ADR-002 section 3.6): the AUDIT_READ code, tenant-admin granted.
            "AUDIT_READ",
            // C-11 ADR-001 section 3: the 29th code, tenant-admin granted (set `all`).
            "RETENTION_PURGE",
            // C-11 ADR-002 (R2): the 30th code, adminOnly = {PLATFORM_ADMIN}.
            "USER_ERASE");

    /**
     * Codes reserved to the platform. {@code app_user} and {@code company} are global rows, so
     * acting on them cannot be delegated to a tenant administrator.
     */
    private static final Set<String> PLATFORM_ONLY =
            Set.of("COMPANY_SUSPEND", "USER_BLOCK_GLOBAL", "USER_CREATE_GLOBAL", "USER_ERASE");

    @Test
    void whenCatalog_thenAuditReadIsGrantedToTenantAdminOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).hasSize(30);
        assertThat(catalog.grantsRole("AUDIT_READ", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("AUDIT_READ", "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("AUDIT_READ", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("AUDIT_READ", "PLATFORM_SUPPORT")).isFalse();
    }

    @Test
    void whenCatalog_thenRetentionPurgeIsThe29thCodeGrantedToTenantAdminOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).hasSize(30);
        assertThat(catalog.allCodes()).contains("RETENTION_PURGE");
        assertThat(catalog.grantsRole("RETENTION_PURGE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("RETENTION_PURGE", "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("RETENTION_PURGE", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("RETENTION_PURGE", "PLATFORM_SUPPORT")).isFalse();
    }

    @Test
    void whenUserErase_thenPlatformAdminOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).contains("USER_ERASE");
        assertThat(catalog.grantsRole("USER_ERASE", "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.codesFor("PLATFORM_ADMIN")).contains("USER_ERASE");
        assertThat(catalog.grantsRole("USER_ERASE", "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.grantsRole("USER_ERASE", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("USER_ERASE", "PLATFORM_SUPPORT")).isFalse();
    }

    @Test
    void whenCatalog_thenEveryCodePresent() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).containsExactlyInAnyOrderElementsOf(ALL_CODES);
    }

    @Test
    void whenStageA_thenMemberHasNoWriteCode() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.codesFor("COMPANY_MEMBER")).containsExactlyInAnyOrder(
                "COMPANY_READ", "USER_READ", "GROUP_READ", "FOLDER_READ", "DOCUMENT_READ", "TYPE_READ");
        assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("FOLDER_MOVE", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("DOCUMENT_WRITE", "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole("GROUP_MANAGE_MEMBERS", "COMPANY_MEMBER")).isFalse();
    }

    @Test
    void whenStageB_thenMemberHasWriteCodes() {
        PermissionCatalog catalog = new PermissionCatalog("B");
        assertThat(catalog.grantsRole("FOLDER_WRITE", "COMPANY_MEMBER")).isTrue();
        assertThat(catalog.grantsRole("FOLDER_MOVE", "COMPANY_MEMBER")).isTrue();
        assertThat(catalog.grantsRole("DOCUMENT_WRITE", "COMPANY_MEMBER")).isTrue();
        assertThat(catalog.grantsRole("GROUP_MANAGE_MEMBERS", "COMPANY_MEMBER")).isFalse();
    }

    @Test
    void whenPlatformSupport_thenOnlyReadCodes() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.codesFor("PLATFORM_SUPPORT")).containsExactlyInAnyOrder(
                "COMPANY_READ", "USER_READ", "GROUP_READ", "FOLDER_READ", "DOCUMENT_READ", "TYPE_READ");
    }

    @Test
    void whenPlatformAdmin_thenAllCodes() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).allMatch(code -> catalog.grantsRole(code, "PLATFORM_ADMIN"));
    }

    @Test
    void whenCompanyAdmin_thenHoldsEveryNonPlatformOnlyCode() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).allMatch(code ->
                PLATFORM_ONLY.contains(code) || catalog.grantsRole(code, "COMPANY_ADMIN"));
        PLATFORM_ONLY.forEach(code ->
                assertThat(catalog.grantsRole(code, "COMPANY_ADMIN"))
                        .as("%s is reserved to the platform", code)
                        .isFalse());
    }

    @Test
    void whenUnknownCode_thenNotGranted() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.isKnownCode("NOPE")).isFalse();
        assertThat(catalog.grantsRole("NOPE", "COMPANY_ADMIN")).isFalse();
    }

    @Test
    void whenBothStages_thenSensitiveDeltaIsExactlyThreeCodes() {
        PermissionCatalog stageA = new PermissionCatalog("A");
        PermissionCatalog stageB = new PermissionCatalog("B");
        Set<String> memberA = stageA.codesFor("COMPANY_MEMBER");
        Set<String> memberB = stageB.codesFor("COMPANY_MEMBER");
        Set<String> delta = new java.util.HashSet<>(memberB);
        delta.removeAll(memberA);
        assertThat(delta).containsExactlyInAnyOrder("FOLDER_WRITE", "FOLDER_MOVE", "DOCUMENT_WRITE");
        Set<String> reverse = new java.util.HashSet<>(memberA);
        reverse.removeAll(memberB);
        assertThat(reverse).isEmpty();
    }

    @Test
    void whenOtherCodes_thenGrantsIdenticalAcrossStages() {
        PermissionCatalog stageA = new PermissionCatalog("A");
        PermissionCatalog stageB = new PermissionCatalog("B");
        Set<String> sensitive = Set.of("FOLDER_WRITE", "FOLDER_MOVE", "DOCUMENT_WRITE");
        String[] roles = {"PLATFORM_ADMIN", "PLATFORM_SUPPORT", "COMPANY_ADMIN", "COMPANY_MEMBER"};
        assertThat(stageA.allCodes()).hasSize(30);
        assertThat(stageB.allCodes()).containsExactlyInAnyOrderElementsOf(stageA.allCodes());
        for (String code : stageA.allCodes()) {
            if (sensitive.contains(code)) {
                continue;
            }
            for (String role : roles) {
                assertThat(stageB.grantsRole(code, role))
                        .as("%s x %s identical across stages", code, role)
                        .isEqualTo(stageA.grantsRole(code, role));
            }
        }
    }

    @Test
    void whenManagementCodes_thenNeverGrantedToMemberInEitherStage() {
        PermissionCatalog stageA = new PermissionCatalog("A");
        PermissionCatalog stageB = new PermissionCatalog("B");
        Set<String> management = Set.of(
                "COMPANY_WRITE", "COMPANY_SUSPEND",
                "USER_WRITE", "USER_BLOCK", "USER_BLOCK_GLOBAL", "USER_CREATE_GLOBAL", "USER_INVITE",
                "GROUP_WRITE", "GROUP_DELETE", "GROUP_BLOCK", "GROUP_MANAGE_MEMBERS",
                "FOLDER_DELETE",
                "DOCUMENT_DELETE", "DOCUMENT_PUBLISH", "DOCUMENT_VERSION_RESTORE",
                "TYPE_WRITE", "TYPE_BLOCK", "TYPE_DELETE");
        management.forEach(code -> {
            assertThat(stageA.grantsRole(code, "COMPANY_MEMBER"))
                    .as("%s denied to COMPANY_MEMBER in stage A", code)
                    .isFalse();
            assertThat(stageB.grantsRole(code, "COMPANY_MEMBER"))
                    .as("%s denied to COMPANY_MEMBER in stage B", code)
                    .isFalse();
        });
    }
}
