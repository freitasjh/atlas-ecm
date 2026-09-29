package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionCatalogTest {

    private static final Set<String> ALL_25 = Set.of(
            "COMPANY_READ", "COMPANY_WRITE", "COMPANY_SUSPEND",
            "USER_READ", "USER_WRITE", "USER_BLOCK", "USER_INVITE",
            "GROUP_READ", "GROUP_WRITE", "GROUP_DELETE", "GROUP_BLOCK", "GROUP_MANAGE_MEMBERS",
            "FOLDER_READ", "FOLDER_WRITE", "FOLDER_MOVE", "FOLDER_DELETE",
            "DOCUMENT_READ", "DOCUMENT_WRITE", "DOCUMENT_DELETE", "DOCUMENT_PUBLISH",
            "DOCUMENT_VERSION_RESTORE",
            "TYPE_READ", "TYPE_WRITE", "TYPE_BLOCK", "TYPE_DELETE");

    @Test
    void whenCatalog_thenAll25CodesPresent() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).containsExactlyInAnyOrderElementsOf(ALL_25);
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
    void whenCompanyAdmin_thenAllCodes() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.allCodes()).allMatch(code ->
                "COMPANY_SUSPEND".equals(code) || catalog.grantsRole(code, "COMPANY_ADMIN"));
        assertThat(catalog.grantsRole("COMPANY_SUSPEND", "COMPANY_ADMIN")).isFalse();
    }

    @Test
    void whenUnknownCode_thenNotGranted() {
        PermissionCatalog catalog = new PermissionCatalog("A");
        assertThat(catalog.isKnownCode("NOPE")).isFalse();
        assertThat(catalog.grantsRole("NOPE", "COMPANY_ADMIN")).isFalse();
    }
}
