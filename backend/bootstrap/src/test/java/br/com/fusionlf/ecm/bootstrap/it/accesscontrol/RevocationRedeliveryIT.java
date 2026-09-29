package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.organization.api.events.GroupDeleted;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B6.3 / RF-SEC-18 / RNF-10 — {@code GroupDeleted} is processed exactly once per
 * {@code processed_event(consumer, idempotency_key)}, in the same transaction as
 * the revocation. Redelivery and concurrent delivery are no-ops, direct grants
 * survive, other tenants and other subjects are untouched.
 */
class RevocationRedeliveryIT extends AbstractIT {

    private static final UUID GROUP = UUID.fromString("e5000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_GROUP = UUID.fromString("e5000000-0000-4000-8000-000000000002");
    private static final UUID OTHER_COMPANY = UUID.fromString("e5000000-0000-4000-8000-0000000000c1");
    private static final UUID OTHER_FOLDER = UUID.fromString("e5000000-0000-4000-8000-0000000000c2");
    private static final UUID OTHER_DOC = UUID.fromString("e5000000-0000-4000-8000-0000000000c3");
    private static final UUID FOREIGN_GROUP = UUID.fromString("e5000000-0000-4000-8000-0000000000c4");

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private GroupService groupService;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        insertGroup(GROUP);
        insertGroup(OTHER_GROUP);
        insertGroupGrant(FIXTURE_COMPANY, GROUP);
        insertGroupGrant(FIXTURE_COMPANY, OTHER_GROUP);
        insertForeignTenantGroupGrant();
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenGroupDeleted_thenOnlyGroupSubjectIsRevoked")
    void whenGroupDeleted_thenOnlyGroupSubjectIsRevoked() {
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));

        assertThat(groupGrantRows(FIXTURE_COMPANY, GROUP)).isZero();
        // direct grant of the member survives the group revocation
        assertThat(directGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
        // other group of the same tenant survives
        assertThat(groupGrantRows(FIXTURE_COMPANY, OTHER_GROUP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenGroupDeleted_thenOtherTenantIsUntouched")
    void whenGroupDeleted_thenOtherTenantIsUntouched() {
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));

        assertThat(groupGrantRows(OTHER_COMPANY, FOREIGN_GROUP)).isEqualTo(1);
        assertThat(grantRowsOfOtherTenant()).isEqualTo(1);
    }

    @Test
    @DisplayName("whenGroupDeletedTwice_thenSecondDeliveryIsNoOp")
    void whenGroupDeletedTwice_thenSecondDeliveryIsNoOp() {
        GroupDeleted event = new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER);

        events.publishEvent(event);
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));

        assertThat(processedCountFor(GROUP)).isEqualTo(1);
        assertThat(groupGrantRows(FIXTURE_COMPANY, GROUP)).isZero();
    }

    @Test
    @DisplayName("whenGroupDeletedThroughProducer_thenProcessedOnceAndRevoked")
    void whenGroupDeletedThroughProducer_thenProcessedOnceAndRevoked() throws Exception {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));

        groupService.delete(GROUP, true);

        assertThat(groupGrantRows(FIXTURE_COMPANY, GROUP)).isZero();
        assertThat(processedCountFor(GROUP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenConcurrentRedelivery_thenExactlyOneEffectiveRevoke")
    void whenConcurrentRedelivery_thenExactlyOneEffectiveRevoke() throws Exception {
        GroupDeleted event = new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER);
        int threads = 6;
        AtomicInteger failures = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));
                } catch (Exception e) {
                    failures.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
            thread.setDaemon(true);
            thread.start();
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();

        assertThat(failures.get()).isZero();
        assertThat(processedCountFor(GROUP)).isEqualTo(1);
        assertThat(groupGrantRows(FIXTURE_COMPANY, GROUP)).isZero();
        assertThat(event.idempotencyKey()).isEqualTo(GROUP + ":deleted:v1");
    }

    @Test
    @DisplayName("whenGroupDeleted_thenProcessedKeyCarriesNoPii")
    void whenGroupDeleted_thenProcessedKeyCarriesNoPii() {
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));

        String key = jdbcTemplate.queryForObject(
                "SELECT idempotency_key FROM processed_event WHERE consumer = 'acl-revocation'", String.class);
        assertThat(key).isEqualTo(GROUP + ":deleted:v1");
        assertThat(key).doesNotContain("@").doesNotContain("acl-fixture");
    }

    @Test
    @DisplayName("whenTwoGroupsDeleted_thenEachProcessedOnce")
    void whenTwoGroupsDeleted_thenEachProcessedOnce() {
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, GROUP, FIXTURE_ADMIN_USER));
        events.publishEvent(new GroupDeleted(FIXTURE_COMPANY, OTHER_GROUP, FIXTURE_ADMIN_USER));

        assertThat(processedCountFor(GROUP)).isEqualTo(1);
        assertThat(processedCountFor(OTHER_GROUP)).isEqualTo(1);
        assertThat(processedTotal()).isEqualTo(2);
    }

    private int processedCountFor(UUID groupId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' "
                        + "AND idempotency_key = ?",
                Integer.class, groupId + ":deleted:v1");
        return count == null ? 0 : count;
    }

    private int processedTotal() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation'", Integer.class);
        return count == null ? 0 : count;
    }

    private int groupGrantRows(UUID companyId, UUID groupId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_group_id = ?",
                Integer.class, companyId, groupId);
        return count == null ? 0 : count;
    }

    private int directGrantRows(UUID companyId, UUID resourceId, UUID companyUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                Integer.class, companyId, resourceId, companyUserId);
        return count == null ? 0 : count;
    }

    private int grantRowsOfOtherTenant() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ?", Integer.class, OTHER_COMPANY);
        return count == null ? 0 : count;
    }

    private void insertGroup(UUID groupId) {
        // organization_group.code must match ^[A-Z0-9_]{2,64}$
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE')",
                groupId, FIXTURE_COMPANY, "GRP_" + groupId.toString().replace("-", "").toUpperCase(), "Group");
    }

    private void insertGroupGrant(UUID companyId, UUID groupId) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_group_id, level) "
                        + "VALUES (?, 'DOCUMENT', ?, ?, 2)",
                companyId, FIXTURE_DRAFT, groupId);
    }

    private void insertForeignTenantGroupGrant() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                OTHER_COMPANY, "Revocation Other Tenant", "Revocation Other Tenant", "90000000000010",
                "revocation-other-tenant", "revocation-other-tenant@example.invalid");
        // organization_group.id is the primary key, so a foreign group needs its own id; the
        // revoke query is company-scoped, so this tenant's rows must never be candidates
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                + "VALUES (?, ?, 'FOREIGN', 'Foreign Group', 'ACTIVE')", FOREIGN_GROUP, OTHER_COMPANY);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                OTHER_FOLDER, OTHER_COMPANY, "/" + OTHER_FOLDER + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                + "inherit_permissions) VALUES (?, ?, ?, ?, 'DRAFT', FALSE)",
                OTHER_DOC, OTHER_COMPANY, OTHER_FOLDER, "Foreign DRAFT");
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_group_id, level) "
                        + "VALUES (?, 'DOCUMENT', ?, ?, 2)",
                OTHER_COMPANY, OTHER_DOC, FOREIGN_GROUP);
    }
}
