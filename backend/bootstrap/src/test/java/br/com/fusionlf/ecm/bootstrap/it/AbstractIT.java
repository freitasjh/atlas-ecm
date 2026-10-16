package br.com.fusionlf.ecm.bootstrap.it;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.document.impl.service.RootFolderCreationGuard;
import br.com.fusionlf.ecm.identity.api.service.TokenIssuer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Base class for real integration tests (SPEC §11.2 / A7).
 *
 * <p>Runs the full Spring context with the real filter chain
 * ({@code JwtAuthenticationFilter} to {@code CompanyContextFilter} to
 * {@code PermissionInterceptor}) against a Testcontainers PostgreSQL 16 and the
 * six Flyway locations. Unit tests never need Docker; only {@code *IT} run with
 * {@code -Pintegration}.</p>
 */
@ActiveProfiles("it")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(AbstractIT.AuthenticatedRequests.class)
public abstract class AbstractIT implements ApplicationContextAware {

    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withCommand("postgres", "-c", "max_connections=300");

    protected static final UUID FIXTURE_COMPANY = UUID.fromString("b0000000-0000-4000-8000-000000000001");
    protected static final UUID FIXTURE_ROOT = UUID.fromString("b0000000-0000-4000-8000-000000000002");
    protected static final UUID FIXTURE_FOLDER = UUID.fromString("b0000000-0000-4000-8000-000000000003");
    protected static final UUID FIXTURE_ADMIN_USER = UUID.fromString("b0000000-0000-4000-8000-000000000010");
    protected static final UUID FIXTURE_MEMBER_USER = UUID.fromString("b0000000-0000-4000-8000-000000000011");
    protected static final UUID FIXTURE_ADMIN_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000030");
    protected static final UUID FIXTURE_MEMBER_MEMBERSHIP = UUID.fromString("b0000000-0000-4000-8000-000000000031");
    protected static final UUID FIXTURE_GROUP = UUID.fromString("b0000000-0000-4000-8000-000000000020");
    protected static final UUID FIXTURE_DRAFT = UUID.fromString("b0000000-0000-4000-8000-000000000040");

    /**
     * B8.1-fix (Y-3): the e-mail literals of this fixture, declared by the fixture owner so that
     * {@code DeniedProjectionAssert} can stay free of fixture knowledge. Every call site of the
     * anti-PII contract passes them as {@code extraForbiddenLiterals}.
     */
    protected static final String FIXTURE_MAIL_LOCAL_PART = "acl-fixture";
    protected static final String FIXTURE_MAIL_DOMAIN = "@example.invalid";

    static {
        POSTGRES.start();
    }

    private static ApplicationContext applicationContext;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    protected MockMvc mockMvc;

    protected JdbcTemplate jdbcTemplate;

    protected TokenIssuer tokenIssuer;

    protected AclGate aclGate;

    @Override
    public void setApplicationContext(ApplicationContext context) {
        applicationContext = context;
    }

    @BeforeEach
    void initHarness() {
        mockMvc = applicationContext.getBean(MockMvc.class);
        jdbcTemplate = applicationContext.getBean(JdbcTemplate.class);
        tokenIssuer = applicationContext.getBean(TokenIssuer.class);
        aclGate = applicationContext.getBean(AclGate.class);
        // The root-folder creation rate window is process state (RootFolderCreationGuard); reset it
        // here so a test that reuses a membership id cannot inherit another test's window.
        applicationContext.getBean(RootFolderCreationGuard.class).reset();
    }

    /**
     * Adds a real {@code Authorization: Bearer <jwt>} header (COMPANY_ADMIN) to
     * every MockMvc request. The JWT is validated by the real
     * {@code JwtAuthenticationFilter}, so migrated ITs exercise the filter chain
     * instead of bypassing it. Tests that need no auth can strip the header.
     */
    @TestConfiguration
    public static class AuthenticatedRequests {

        @Bean
        public MockMvcBuilderCustomizer authenticatedByDefault(TokenIssuer tokenIssuer) {
            String token = new TestAuthHelper(tokenIssuer).token("COMPANY_ADMIN");
            return builder -> builder.defaultRequest(get("/").header("Authorization", "Bearer " + token));
        }
    }

    protected String bearer(String... roles) {
        return new TestAuthHelper(tokenIssuer).bearer(roles);
    }

    protected String bearerForCompany(UUID companyId, String... roles) {
        return new TestAuthHelper(tokenIssuer).bearer(companyId, roles);
    }

    protected String bearerForCompany(UUID userId, UUID companyId, String... roles) {
        return new TestAuthHelper(tokenIssuer).bearer(userId, companyId, roles);
    }

    protected String bearerForCompany(UUID userId, UUID companyId, UUID companyUserId, String... roles) {
        return new TestAuthHelper(tokenIssuer).bearer(userId, companyId, companyUserId, roles);
    }

    protected String bearerWithoutCompany(String... roles) {
        return new TestAuthHelper(tokenIssuer).bearerWithoutCompany(roles);
    }

    protected void resetDatabase() {
        DatabaseCleaner.reset(jdbcTemplate);
    }

    /**
     * Seeds the secure ACL fixture used by the pre-enforcement IT batch.
     * Fixture data is synthetic and tenant-scoped; no production seed is used.
     *
     * <p>B8.1 review (Y-4): the raw SQL was duplicated verbatim in
     * {@code AclEnforcementDisabledFailClosedIT}, which then drifted from this helper. The rows
     * now live in {@link #seedAclFixtureRows()} - which performs <strong>no</strong> self-check -
     * and only this method adds the gate-level assertions. A test that must not go through
     * {@code AclGate} (the fail-closed class, where the gate is exactly the component under test)
     * calls {@link #seedAclFixtureRows()} and asserts through the database instead.</p>
     */
    protected void seedSecureAclFixture() {
        resetDatabase();
        seedAclFixtureRows();

        grantRootManageOnly(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP);
        grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT,
                FIXTURE_MEMBER_MEMBERSHIP, PermissionLevel.READ);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, FIXTURE_ROOT)).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, FIXTURE_COMPANY)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE company_id = ? AND status = 'ACTIVE'",
                Integer.class, FIXTURE_COMPANY)).isEqualTo(2);
        assertThat(aclGate.load(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, List.of()),
                ResourceType.FOLDER, FIXTURE_ROOT, List.of()).level()).isEqualTo(PermissionLevel.MANAGE);
        assertThat(aclGate.load(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of(FIXTURE_GROUP)),
                ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(new PathNode(FIXTURE_FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)))
                .level()).isEqualTo(PermissionLevel.READ);
    }

    /**
     * The fixture rows only, with no self-verification. Shared with
     * {@code AclEnforcementDisabledFailClosedIT}, which cannot assert through {@code AclGate}
     * because that gate is the component required to fail closed there (B8.1 review, Y-4).
     * Callers must call {@link #resetDatabase()} first.
     */
    protected void seedAclFixtureRows() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                        + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                        + "('PLATFORM_SUPPORT', 'PLATFORM', 'Platform support'), "
                        + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                        + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                FIXTURE_COMPANY, "ACL Fixture Company", "ACL Fixture Company", "90000000000001",
                "acl-fixture-company", "acl-fixture-company@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                FIXTURE_ADMIN_USER, "acl-fixture-admin@example.invalid", "ACL Fixture Admin");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                FIXTURE_MEMBER_USER, "acl-fixture-member@example.invalid", "ACL Fixture Member");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                FIXTURE_ADMIN_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                FIXTURE_MEMBER_MEMBERSHIP, FIXTURE_COMPANY, FIXTURE_MEMBER_USER);
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE')",
                FIXTURE_GROUP, FIXTURE_COMPANY, "ACL_FIXTURE", "ACL Fixture Group");
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?)",
                FIXTURE_GROUP, FIXTURE_MEMBER_MEMBERSHIP);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                FIXTURE_ROOT, FIXTURE_COMPANY, "/" + FIXTURE_ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Fixture', ?, 1, TRUE)",
                FIXTURE_FOLDER, FIXTURE_COMPANY, FIXTURE_ROOT,
                "/" + FIXTURE_ROOT + "/" + FIXTURE_FOLDER + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, inherit_permissions) "
                        + "VALUES (?, ?, ?, ?, 'DRAFT', TRUE)",
                FIXTURE_DRAFT, FIXTURE_COMPANY, FIXTURE_FOLDER, "Fixture DRAFT");

    }

    protected void grantRootManageOnly(UUID companyId, UUID rootFolderId, UUID companyUserId) {
        if (companyId == null || rootFolderId == null || companyUserId == null) {
            return;
        }
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'FOLDER', ?, ?, 4) ON CONFLICT DO NOTHING",
                companyId, rootFolderId, companyUserId);
    }

    protected void grantDirect(UUID companyId, ResourceType resourceType, UUID resourceId,
                               UUID companyUserId, PermissionLevel level) {
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                companyId, resourceType.name(), resourceId, companyUserId, level.value());
    }

    /**
     * Seeds the minimum ACL needed by the L2 gate: a direct {@code MANAGE}
     * grant for the given membership and explicit {@code READ} grants for other
     * active memberships. No EVERYONE grant is created by this helper.
     */
    protected void grantRootManage(UUID companyId, UUID rootFolderId, UUID companyUserId) {
        if (companyId == null || rootFolderId == null) {
            return;
        }
        jdbcTemplate.update("UPDATE folders SET inherit_permissions = FALSE, path = '/' || id || '/' "
                        + "WHERE id = ? AND company_id = ? AND code = 'ROOT'",
                rootFolderId, companyId);
        grantRootManageOnly(companyId, rootFolderId, companyUserId);
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_user_id, level) "
                        + "SELECT ?, 'FOLDER', ?, cu.id, 1 FROM company_user cu "
                        + "WHERE cu.company_id = ? AND cu.status = 'ACTIVE' "
                        + "ON CONFLICT DO NOTHING",
                companyId, rootFolderId, companyId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                        + "AND resource_id = ? AND subject_user_id = ? AND level = 4",
                Integer.class, companyId, rootFolderId, companyUserId)).isOne();
        assertThat(aclGate.load(
                new NodeSubject(companyId, companyUserId, List.of()),
                ResourceType.FOLDER, rootFolderId, List.of()).level()).isEqualTo(PermissionLevel.MANAGE);
    }
}
