package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * USER_BLOCK_GLOBAL — the platform-only code for {@code POST /internal/users/{id}/block-global}
 * and {@code POST /internal/users/{id}/unblock-global}.
 *
 * <p>Breach closed by this class: {@code app_user} is a GLOBAL row (no {@code tenant_id}),
 * so blocking it affects every tenant the person belongs to. The code used to be
 * {@code USER_BLOCK}, granted to {@code {PLATFORM_ADMIN, COMPANY_ADMIN}}, which let a
 * {@code COMPANY_ADMIN} of tenant X block globally an {@code app_user} that only ever had a
 * membership in tenant Y.</p>
 *
 * <p>The grants are asserted per role and by the exact set, so that neither a future
 * widening of {@code USER_BLOCK_GLOBAL} nor a narrowing of the pre-existing
 * {@code USER_BLOCK} can pass unnoticed.</p>
 */
class GlobalBlockPermissionTest {

    private static final String USER_BLOCK = "USER_BLOCK";
    private static final String USER_BLOCK_GLOBAL = "USER_BLOCK_GLOBAL";
    private static final String USER_CREATE_GLOBAL = "USER_CREATE_GLOBAL";
    private static final String USER_ERASE = "USER_ERASE";

    @Test
    @DisplayName("USER_BLOCK_GLOBAL is a known code, otherwise PermissionInterceptor denies fail-closed")
    void whenGlobalBlockCode_thenIsKnown() {
        assertThat(new PermissionCatalog("A").isKnownCode(USER_BLOCK_GLOBAL)).isTrue();
    }

    @Test
    @DisplayName("USER_BLOCK_GLOBAL is granted to PLATFORM_ADMIN only")
    void whenGlobalBlockCode_thenGrantedToPlatformAdminOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.codesFor("PLATFORM_ADMIN")).contains(USER_BLOCK_GLOBAL);
    }

    @Test
    @DisplayName("USER_BLOCK_GLOBAL is NOT granted to COMPANY_ADMIN -- the breach being closed")
    void whenGlobalBlockCode_thenCompanyAdminIsRefused() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.codesFor("COMPANY_ADMIN")).doesNotContain(USER_BLOCK_GLOBAL);
    }

    @Test
    @DisplayName("USER_BLOCK_GLOBAL is NOT granted to COMPANY_MEMBER or PLATFORM_SUPPORT")
    void whenGlobalBlockCode_thenNoLowerRoleHasIt() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "PLATFORM_SUPPORT")).isFalse();
        assertThat(catalog.codesFor("COMPANY_MEMBER")).doesNotContain(USER_BLOCK_GLOBAL);
        assertThat(catalog.codesFor("PLATFORM_SUPPORT")).doesNotContain(USER_BLOCK_GLOBAL);
    }

    @Test
    @DisplayName("USER_BLOCK_GLOBAL holds exactly PLATFORM_ADMIN, in every rollout stage")
    void whenGlobalBlockCode_thenExactGrantSetInEveryStage() {
        for (String stage : List.of("A", "B")) {
            assertThat(new PermissionCatalog(stage).codesFor("PLATFORM_ADMIN"))
                    .as("stage %s: PLATFORM_ADMIN keeps the global block", stage)
                    .contains(USER_BLOCK_GLOBAL);
            assertThat(new PermissionCatalog(stage).grantsRole(USER_BLOCK_GLOBAL, "COMPANY_ADMIN"))
                    .as("stage %s: COMPANY_ADMIN never holds the global block", stage)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("USER_BLOCK_GLOBAL is a separate code -- USER_BLOCK alone must not authorize a global block")
    void whenGlobalBlockCode_thenDistinctFromUserBlock() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        // the tenant-scoped code keeps its grant, and still does not imply the global one
        assertThat(catalog.grantsRole(USER_BLOCK, "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.grantsRole(USER_BLOCK_GLOBAL, "PLATFORM_ADMIN")).isTrue();
    }

    @Test
    @DisplayName("USER_BLOCK grant is INTACT: the company_users block/unblock pair still works")
    void whenCompanyAdmin_thenUserBlockGrantSurvives() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_BLOCK, "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.grantsRole(USER_BLOCK, "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.codesFor("COMPANY_ADMIN")).contains(USER_BLOCK);
    }

    @Test
    @DisplayName("no pre-existing grant was removed or demoted by adding USER_BLOCK_GLOBAL")
    void whenAddingGlobalBlockCode_thenEveryOtherGrantIsUnchanged() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole("COMPANY_SUSPEND", "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.grantsRole("COMPANY_SUSPEND", "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("USER_WRITE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("USER_INVITE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("GROUP_BLOCK", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("GROUP_DELETE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("FOLDER_DELETE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("DOCUMENT_DELETE", "COMPANY_ADMIN")).isTrue();
        assertThat(catalog.grantsRole("TYPE_DELETE", "COMPANY_ADMIN")).isTrue();

        // PLATFORM_ADMIN keeps every code of the catalog, the new one included
        assertThat(catalog.allCodes()).allMatch(code -> catalog.grantsRole(code, "PLATFORM_ADMIN"));

        // COMPANY_ADMIN lacks exactly the platform-only codes and nothing else.
        // Computed over the whole catalog: codesFor() only returns what the role HAS.
        // USER_CREATE_GLOBAL joined the set with acl-global-row-scope (A-3): creating a
        // membership-less app_user is a global operation by nature, the same reasoning as
        // USER_BLOCK_GLOBAL, and the tenant-scoped creation paths are untouched.
        // USER_ERASE joined with C-11 ADR-002 (R2): erasing a GLOBAL app_user is a platform
        // operation, so tenant administrators are refused by code (403, never 404).
        assertThat(catalog.allCodes().stream()
                .filter(code -> !catalog.grantsRole(code, "COMPANY_ADMIN"))
                .toList())
                .as("COMPANY_ADMIN must lack only the platform-only codes")
                .containsExactlyInAnyOrder("COMPANY_SUSPEND", USER_BLOCK_GLOBAL, USER_CREATE_GLOBAL, USER_ERASE);

        // read codes for members and support are untouched
        assertThat(catalog.codesFor("COMPANY_MEMBER")).containsExactlyInAnyOrder(
                "COMPANY_READ", "USER_READ", "GROUP_READ", "FOLDER_READ", "DOCUMENT_READ", "TYPE_READ");
        assertThat(catalog.codesFor("PLATFORM_SUPPORT")).containsExactlyInAnyOrder(
                "COMPANY_READ", "USER_READ", "GROUP_READ", "FOLDER_READ", "DOCUMENT_READ", "TYPE_READ");
    }

    @Test
    @DisplayName("the catalog grew by exactly one code")
    void whenAddingGlobalBlockCode_thenCatalogGrewByOne() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        // Catalog chain: 26 after USER_BLOCK_GLOBAL, 27 after USER_CREATE_GLOBAL (A-3),
        // 28 after AUDIT_READ (C-10 COV-010), 29 after RETENTION_PURGE (C-11 ADR-001),
        // 30 after USER_ERASE (C-11 ADR-002).
        assertThat(catalog.allCodes()).hasSize(30).contains(
                USER_BLOCK_GLOBAL, USER_CREATE_GLOBAL, "AUDIT_READ", "RETENTION_PURGE", USER_ERASE);
        assertThat(Set.copyOf(catalog.allCodes())).containsAll(Set.of(
                "COMPANY_READ", "COMPANY_WRITE", "COMPANY_SUSPEND",
                "USER_READ", "USER_WRITE", USER_BLOCK, USER_BLOCK_GLOBAL, USER_CREATE_GLOBAL,
                "USER_INVITE"));
    }

    @Test
    @DisplayName("USER_ERASE (30th code) is PLATFORM_ADMIN-only -- app_user is a GLOBAL row")
    void whenUserEraseCode_thenGrantedToPlatformAdminOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.isKnownCode(USER_ERASE)).isTrue();
        assertThat(catalog.grantsRole(USER_ERASE, "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.codesFor("PLATFORM_ADMIN")).contains(USER_ERASE);
        assertThat(catalog.grantsRole(USER_ERASE, "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.grantsRole(USER_ERASE, "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole(USER_ERASE, "PLATFORM_SUPPORT")).isFalse();
    }
}
