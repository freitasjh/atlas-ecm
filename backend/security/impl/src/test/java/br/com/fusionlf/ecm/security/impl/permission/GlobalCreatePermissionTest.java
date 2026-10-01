package br.com.fusionlf.ecm.security.impl.permission;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * acl-global-row-scope (A-3) — {@code USER_CREATE_GLOBAL}, the code of
 * {@code POST /internal/users}.
 *
 * <p>Measured before it existed: {@code POST /internal/users} carried {@code USER_WRITE}, granted
 * to {@code {PLATFORM_ADMIN, COMPANY_ADMIN}}, and a {@code COMPANY_ADMIN} of tenant X answered
 * <b>201</b> with an {@code app_user} row carrying <b>zero</b> {@code company_user} rows — a global
 * row that belongs to no tenant. It is the same reasoning as {@code USER_BLOCK_GLOBAL}: an
 * operation that acts on a row with no tenant of its own is global <i>by nature</i>, and the
 * catalog is where that is expressed.</p>
 *
 * <p>What must NOT be narrowed: {@code USER_WRITE} itself, because
 * {@code PUT /internal/company-users/{id}} (the tenant-scoped rename) and the in-tenant
 * {@code username} write of {@code PUT /internal/users/{id}} are capabilities a tenant
 * administrator legitimately has. That is why this is a NEW code on ONE operation instead of a
 * narrowing of {@code USER_WRITE}.</p>
 */
class GlobalCreatePermissionTest {

    private static final String USER_WRITE = "USER_WRITE";
    private static final String USER_CREATE_GLOBAL = "USER_CREATE_GLOBAL";
    private static final String USER_INVITE = "USER_INVITE";

    @Test
    @DisplayName("USER_CREATE_GLOBAL is a known code, or PermissionInterceptor denies fail-closed")
    void whenCreateGlobalCode_thenIsKnown() {
        assertThat(new PermissionCatalog("A").isKnownCode(USER_CREATE_GLOBAL)).isTrue();
    }

    @Test
    @DisplayName("USER_CREATE_GLOBAL is granted to PLATFORM_ADMIN only")
    void whenCreateGlobalCode_thenPlatformOnly() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_CREATE_GLOBAL, "PLATFORM_ADMIN")).isTrue();
        assertThat(catalog.codesFor("PLATFORM_ADMIN")).contains(USER_CREATE_GLOBAL);
        assertThat(catalog.grantsRole(USER_CREATE_GLOBAL, "COMPANY_ADMIN")).isFalse();
        assertThat(catalog.codesFor("COMPANY_ADMIN")).doesNotContain(USER_CREATE_GLOBAL);
        assertThat(catalog.grantsRole(USER_CREATE_GLOBAL, "COMPANY_MEMBER")).isFalse();
        assertThat(catalog.grantsRole(USER_CREATE_GLOBAL, "PLATFORM_SUPPORT")).isFalse();
    }

    @Test
    @DisplayName("USER_WRITE is NOT narrowed: the tenant-scoped write paths keep it")
    void whenCreateGlobalCode_thenUserWriteUntouched() {
        PermissionCatalog catalog = new PermissionCatalog("A");

        assertThat(catalog.grantsRole(USER_WRITE, "COMPANY_ADMIN"))
                .as("PUT /internal/company-users/{id} and the in-tenant PUT /internal/users/{id} "
                        + "genuinely belong to a tenant administrator; narrowing USER_WRITE would "
                        + "take the `username` write away, which no other endpoint can serve")
                .isTrue();
        assertThat(catalog.grantsRole(USER_INVITE, "COMPANY_ADMIN"))
                .as("the tenant-scoped way to add a person must keep working for a tenant admin")
                .isTrue();
    }

    @Test
    @DisplayName("the new code holds in both ACL stages")
    void whenCreateGlobalCode_thenBothStages() {
        assertThat(new PermissionCatalog("A").grantsRole(USER_CREATE_GLOBAL, "COMPANY_ADMIN")).isFalse();
        assertThat(new PermissionCatalog("B").grantsRole(USER_CREATE_GLOBAL, "COMPANY_ADMIN")).isFalse();
        assertThat(new PermissionCatalog("B").grantsRole(USER_CREATE_GLOBAL, "PLATFORM_ADMIN")).isTrue();
    }
}
