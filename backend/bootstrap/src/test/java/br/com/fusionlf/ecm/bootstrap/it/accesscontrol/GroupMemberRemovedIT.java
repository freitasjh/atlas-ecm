package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.organization.api.service.GroupMemberService;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B6.3 / RF-SEC-16 / SEC-17 — {@code GroupMemberRemoved} means "left the group":
 * direct grants are preserved, the group grant rows are <b>not</b> deleted, and
 * only the group subject stops counting. The producer must never emit a
 * membership event for a group exit.
 */
class GroupMemberRemovedIT extends AbstractIT {

    /** the group seeded by {@code seedSecureAclFixture} */
    private static final UUID GROUP = FIXTURE_GROUP;
    private static final UUID OTHER_GROUP = UUID.fromString("e3000000-0000-4000-8000-000000000002");

    @Autowired
    private GroupMemberService memberService;

    @Autowired
    private GroupMembershipQuery membershipQuery;

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        // grants reference the group subject, so the groups must exist first (FK)
        insertGroup(OTHER_GROUP, "OTHER_GROUP");
        insertGroupGrant(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, GROUP, PermissionLevel.MANAGE);
        insertGroupGrant(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, OTHER_GROUP, PermissionLevel.READ);
        // GROUP membership is already seeded by seedSecureAclFixture()
        insertGroupMember(OTHER_GROUP, FIXTURE_MEMBER_MEMBERSHIP);
        // direct grant already seeded by seedSecureAclFixture(): READ on the DRAFT
        assertThat(grantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("whenMemberRemoved_thenDirectGrantPreservedAndGroupSubjectStopsCounting")
    void whenMemberRemoved_thenDirectGrantPreservedAndGroupSubjectStopsCounting() throws Exception {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));
        assertThat(membershipQuery.findActiveGroupIds(FIXTURE_MEMBER_MEMBERSHIP))
                .containsExactlyInAnyOrder(GROUP, OTHER_GROUP);

        memberService.removeMember(GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        // group membership is gone at request time -> the deleted group no longer counts
        assertThat(membershipQuery.findActiveGroupIds(FIXTURE_MEMBER_MEMBERSHIP))
                .containsExactly(OTHER_GROUP);
        // the remaining group still grants READ, the direct grant is untouched
        assertThat(effectiveLevelForMember()).isEqualTo(PermissionLevel.READ);

        CompanyContext.clear();
        assertThat(grantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
        // the group grant row of the left group is preserved, not deleted
        assertThat(groupGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, GROUP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMemberRemovedFromLastGroup_thenDirectGrantStillEffectiveAndGroupGrantDenied")
    void whenMemberRemovedFromLastGroup_thenDirectGrantStillEffectiveAndGroupGrantDenied() throws Exception {
        jdbcTemplate.update("DELETE FROM group_member WHERE group_id IN (?, ?)",
                GROUP, OTHER_GROUP);
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?)",
                OTHER_GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        memberService.removeMember(OTHER_GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        assertThat(membershipQuery.findActiveGroupIds(FIXTURE_MEMBER_MEMBERSHIP)).isEmpty();
        assertThat(effectiveLevelForMember()).isEqualTo(PermissionLevel.READ);
        assertThat(groupGrantRows(FIXTURE_COMPANY, FIXTURE_DRAFT, OTHER_GROUP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMemberRemoved_thenEventIsMarkedProcessedExactlyOnce")
    void whenMemberRemoved_thenEventIsMarkedProcessedExactlyOnce() throws Exception {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));

        memberService.removeMember(GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        assertThat(processedCountFor(FIXTURE_GROUP, FIXTURE_MEMBER_MEMBERSHIP)).isEqualTo(1);
    }

    @Test
    @DisplayName("whenMemberRemoved_thenNoMembershipEventIsRecorded")
    void whenMemberRemoved_thenNoMembershipEventIsRecorded() throws Exception {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));

        memberService.removeMember(GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        assertThat(processedCountBySuffix(":membership:blocked:v1")).isZero();
        assertThat(processedCountBySuffix(":membership:removed:v1")).isZero();
    }

    @Test
    @DisplayName("whenMemberRemoved_thenProcessedKeyCarriesNoPii")
    void whenMemberRemoved_thenProcessedKeyCarriesNoPii() throws Exception {
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP, List.of("COMPANY_ADMIN"));

        memberService.removeMember(GROUP, FIXTURE_MEMBER_MEMBERSHIP);

        String key = jdbcTemplate.queryForObject(
                "SELECT idempotency_key FROM processed_event WHERE consumer = 'acl-revocation'", String.class);
        assertThat(key).isEqualTo(GROUP + ":" + FIXTURE_MEMBER_MEMBERSHIP + ":removed:v1");
        assertThat(key).doesNotContain("@").doesNotContain("acl-fixture-member");
    }

    private PermissionLevel effectiveLevelForMember() {
        return aclGate.load(
                new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP,
                        membershipQuery.findActiveGroupIds(FIXTURE_MEMBER_MEMBERSHIP)),
                ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(new PathNode(FIXTURE_FOLDER, 1, true), new PathNode(FIXTURE_ROOT, 0, false)))
                .level();
    }

    private int grantRows(UUID companyId, UUID resourceId, UUID companyUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                Integer.class, companyId, resourceId, companyUserId);
        return count == null ? 0 : count;
    }

    private int groupGrantRows(UUID companyId, UUID resourceId, UUID groupId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_group_id = ?",
                Integer.class, companyId, resourceId, groupId);
        return count == null ? 0 : count;
    }

    private int processedCountFor(UUID groupId, UUID companyUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' "
                        + "AND idempotency_key = ?",
                Integer.class, groupId + ":" + companyUserId + ":removed:v1");
        return count == null ? 0 : count;
    }

    private int processedCountBySuffix(String suffix) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-revocation' "
                        + "AND idempotency_key LIKE '%' || ?",
                Integer.class, suffix);
        return count == null ? 0 : count;
    }

    private void insertGroup(UUID groupId, String code) {
        jdbcTemplate.update("INSERT INTO organization_group (id, company_id, code, name, status) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE')", groupId, FIXTURE_COMPANY, code, code);
    }

    private void insertGroupGrant(UUID companyId, ResourceType type, UUID resourceId, UUID groupId,
                                  PermissionLevel level) {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_group_id, level) "
                        + "VALUES (?, ?, ?, ?, ?)",
                companyId, type.name(), resourceId, groupId, level.value());
    }

    private void insertGroupMember(UUID groupId, UUID companyUserId) {
        jdbcTemplate.update("INSERT INTO group_member (group_id, company_user_id) VALUES (?, ?)",
                groupId, companyUserId);
    }
}
