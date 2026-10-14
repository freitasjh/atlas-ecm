package br.com.fusionlf.ecm.bootstrap.it.identity;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-015 onboarding exception: a {@code PLATFORM_ADMIN} may invite the FIRST
 * {@code COMPANY_ADMIN} of a client company that has no active admin — and
 * nothing more. Once an active admin exists, any further invite to that client
 * tenant is a uniform 404.
 *
 * <p>Uses the real {@code CompanyUserService} (no mocks) against JDBC-seeded rows.
 * Each test owns a distinct client company so method order cannot leak state.</p>
 */
class CompanyUserOnboardingIT extends AbstractIT {

    private static final UUID PLATFORM_COMPANY = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID PLATFORM_ACTOR = UUID.fromString("00000000-0000-0000-0000-0000000000c7");
    private static final UUID CLIENT_EMPTY = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final UUID CLIENT_WITH_ADMIN = UUID.fromString("00000000-0000-0000-0000-0000000000c5");
    private static final UUID CLIENT_NON_ADMIN = UUID.fromString("00000000-0000-0000-0000-0000000000c6");
    private static final UUID CLIENT_ADMIN_USER = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    private static final UUID CLIENT_ADMIN_MEMBERSHIP = UUID.fromString("00000000-0000-0000-0000-0000000000c4");

    @BeforeEach
    void seedCompanies() {
        // Self-sufficient: the invite path resolves COMPANY_ADMIN through the `role` table, and
        // this class does not reset the database, so it must not depend on a sibling IT having
        // seeded the roles (the dependency surfaced as a flake once the IT set grew).
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        insertCompany(PLATFORM_COMPANY, "Atlas Platform Onboarding", "atlas-platform-onb", "10000000000003");
        insertCompany(CLIENT_EMPTY, "Cliente Onboarding Vazio", "atlas-client-onb-empty", "10000000000004");
        insertCompany(CLIENT_WITH_ADMIN, "Cliente Onboarding Com Admin", "atlas-client-onb-admin", "10000000000005");
        insertCompany(CLIENT_NON_ADMIN, "Cliente Onboarding Membros", "atlas-client-onb-member", "10000000000006");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'platform.actor@atlas.local', 'Platform Actor', 'ACTIVE') ON CONFLICT DO NOTHING",
                PLATFORM_ACTOR);
    }

    private String platformBearer() {
        return bearerForCompany(PLATFORM_ACTOR, PLATFORM_COMPANY, "PLATFORM_ADMIN");
    }

    @Test
    @DisplayName("first COMPANY_ADMIN of an admin-less client company -> 201")
    void whenFirstCompanyAdmin_thenAllowed() throws Exception {
        String bearer = platformBearer();

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(CLIENT_EMPTY, "first.admin@atlas.local")))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("second COMPANY_ADMIN once an active admin exists -> 404")
    void whenSecondCompanyAdmin_then404() throws Exception {
        seedActiveCompanyAdmin(CLIENT_WITH_ADMIN);
        String bearer = platformBearer();

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(CLIENT_WITH_ADMIN, "second.admin@atlas.local")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("inviting a non-admin role cross-tenant -> 404")
    void whenNonAdminRoleCrossTenant_then404() throws Exception {
        String bearer = platformBearer();

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":\"" + CLIENT_NON_ADMIN + "\",\"email\":\"member@atlas.local\","
                                + "\"name\":\"Member\",\"roleIds\":[\"COMPANY_MEMBER\"]}"))
                .andExpect(status().isNotFound());
    }

    private String inviteBody(UUID companyId, String email) {
        return "{\"companyId\":\"" + companyId + "\",\"email\":\"" + email + "\","
                + "\"name\":\"Admin\",\"roleIds\":[\"COMPANY_ADMIN\"]}";
    }

    private void seedActiveCompanyAdmin(UUID companyId) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'active.admin@atlas.local', 'Active Admin', 'ACTIVE') ON CONFLICT DO NOTHING",
                CLIENT_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT DO NOTHING",
                CLIENT_ADMIN_MEMBERSHIP, companyId, CLIENT_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                        + "SELECT ?, id FROM role WHERE code = 'COMPANY_ADMIN' ON CONFLICT DO NOTHING",
                CLIENT_ADMIN_MEMBERSHIP);
    }

    private void insertCompany(UUID id, String name, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb) ON CONFLICT DO NOTHING",
                id, name, name, document, slug, slug + "@atlas.local");
    }
}
