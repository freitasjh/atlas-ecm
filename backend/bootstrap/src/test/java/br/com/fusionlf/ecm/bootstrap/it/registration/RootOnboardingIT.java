package br.com.fusionlf.ecm.bootstrap.it.registration;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.api.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

class RootOnboardingIT extends AbstractIT {

    @Autowired
    private RegistrationService registrationService;

    @MockitoSpyBean
    private RootGrantSeeder rootGrantSeeder;

    @BeforeEach
    void resetDatabaseWithRoles() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    @Test
    void whenRegistrationSucceeds_thenRootIsClosedWithManageAndBaseline() {
        RegistrationResult result = registrationService.register(
                company("52998224725", "Root Onboarding"),
                admin("root-onboarding@example.invalid"),
                "Secret123",
                "10.20.0.1");

        UUID companyId = result.company().getId();
        UUID rootId = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, companyId);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, rootId)).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, companyId, rootId, result.companyUserId())).isOne();
        // ADR-024: the root also carries the node-local EVERYONE WRITE baseline.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE "
                        + "AND grant_origin = 'ROOT_BASELINE' AND level = 2",
                Integer.class, companyId)).isOne();
    }

    @Test
    void whenRegistrationRetries_thenRowsRemainUnique() {
        Company company = company("52998224725", "Root Retry");
        User admin = admin("root-retry@example.invalid");
        RegistrationResult first = registrationService.register(company, admin, "Secret123", "10.20.0.2");

        assertThatThrownBy(() -> registrationService.register(company, admin, "Secret123", "10.20.0.2"))
                .isInstanceOf(BaseException.class);

        UUID companyId = first.company().getId();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'", Integer.class, companyId))
                .isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE company_id = ?", Integer.class, companyId)).isOne();
        // MANAGE (admin) + the node-local baseline; scoped to the ROOT (ADR-022 rev.3: the
        // personal folder carries its own owner grant).
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' AND f.code = 'ROOT'",
                Integer.class, companyId)).isEqualTo(2);
    }

    @Test
    void whenExistingRootHasManualGrant_thenSeederPreservesIt() {
        RegistrationResult result = registrationService.register(
                company("52998224725", "Root Manual Grant"),
                admin("root-manual@example.invalid"),
                "Secret123",
                "10.20.0.3");
        UUID companyId = result.company().getId();
        UUID rootId = jdbcTemplate.queryForObject(
                "SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'", UUID.class, companyId);
        UUID memberUserId = UUID.randomUUID();
        UUID memberCompanyUserId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                memberUserId, "root-manual-member@example.invalid", "Root Manual Member");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                memberCompanyUserId, companyId, memberUserId);
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, ?, 1, 'MANUAL')",
                companyId, rootId, memberCompanyUserId);

        rootGrantSeeder.seedRoot(companyId, rootId, result.companyUserId());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_id = ? "
                        + "AND subject_user_id = ? AND level = 1 AND grant_origin = 'MANUAL'",
                Integer.class, companyId, rootId, memberCompanyUserId)).isOne();
        // ADR-024: the root also carries the node-local EVERYONE WRITE baseline.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE "
                        + "AND grant_origin = 'ROOT_BASELINE' AND level = 2",
                Integer.class, companyId)).isOne();
    }

    @Test
    void whenRootSeedFails_thenRegistrationRollsBackCompanyUserMembershipAndRoot() {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new DomainException("root seed failure");
        }).when(rootGrantSeeder).seedRoot(any(UUID.class), any(UUID.class));

        Company company = company("52998224725", "Root Rollback");
        User admin = admin("root-rollback@example.invalid");

        assertThatThrownBy(() -> registrationService.register(company, admin, "Secret123", "10.20.0.4"))
                .isInstanceOf(DomainException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company WHERE document = ?", Integer.class, "52998224725")).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE email = ?", Integer.class, "root-rollback@example.invalid"))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id IN "
                        + "(SELECT id FROM company WHERE document = ?)", Integer.class, "52998224725")).isZero();
    }

    @Test
    void whenCreatorBelongsToAnotherCompany_thenSeederFailsBeforeCreatingRoot() {
        UUID companyId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, "Cross Company", "Cross Company", "52998224725", "cross-company",
                "cross-company@example.invalid");
        RegistrationResult otherCompany = registrationService.register(
                company("11144477735", "Other Company"),
                admin("other-company@example.invalid"),
                "Secret123",
                "10.20.0.5");

        assertThatThrownBy(() -> rootGrantSeeder.seedRoot(companyId, otherCompany.companyUserId()))
                .isInstanceOf(DomainException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ?", Integer.class, companyId)).isZero();
    }

    private Company company(String document, String name) {
        Company company = new Company();
        company.setLegalName(name);
        company.setTradeName(name);
        company.setDocument(Document.of(document));
        company.setSlug(name.toLowerCase().replace(' ', '-'));
        return company;
    }

    private User admin(String email) {
        User user = new User();
        user.setName("Root Administrator");
        user.setEmail(Email.of(email));
        return user;
    }

    // Batch 5.1 (red-1): public registration writes EXACTLY ONE audit row --
    // COMPANY_REGISTERED with the result companyId and honest NULL actors.

    @Test
    void whenRegistrationSucceeds_thenExactlyOneCompanyRegisteredRowWithNullActors() {
        RegistrationResult result = registrationService.register(
                company("52998224725", "Audit One Row"),
                admin("audit-one-row@example.invalid"),
                "Secret123",
                "10.20.9.1");
        UUID companyId = result.company().getId();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE company_id = ?", Integer.class, companyId))
                .isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT action FROM audit_event WHERE company_id = ?", String.class, companyId))
                .isEqualTo("COMPANY_REGISTERED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE company_id = ? AND actor_user_id IS NULL "
                        + "AND actor_company_user_id IS NULL", Integer.class, companyId))
                .isOne();
    }

    @Test
    void whenRootSeedFails_thenZeroAuditRowsOrphan() {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new DomainException("root seed failure");
        }).when(rootGrantSeeder).seedRoot(any(UUID.class), any(UUID.class));

        assertThatThrownBy(() -> registrationService.register(
                company("52998224725", "Audit Rollback"),
                admin("audit-rollback@example.invalid"),
                "Secret123",
                "10.20.9.2"))
                .isInstanceOf(DomainException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class))
                .isZero();
    }
}
