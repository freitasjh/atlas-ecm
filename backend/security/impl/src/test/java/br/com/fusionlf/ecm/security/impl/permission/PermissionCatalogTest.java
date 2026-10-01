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
            "TYPE_READ", "TYPE_WRITE", "TYPE_BLOCK", "TYPE_DELETE");

    /**
     * Codes reserved to the platform. {@code app_user} and {@code company} are global rows, so
     * acting on them cannot be delegated to a tenant administrator.
     */
    private static final Set<String> PLATFORM_ONLY =
            Set.of("COMPANY_SUSPEND", "USER_BLOCK_GLOBAL", "USER_CREATE_GLOBAL");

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
}
