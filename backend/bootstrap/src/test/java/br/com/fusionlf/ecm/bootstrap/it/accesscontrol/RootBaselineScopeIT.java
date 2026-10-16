package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BE-05 / RF-01 + RF-02 — the root baseline is readable by every member and <b>does not propagate</b>
 * to the content below it.
 *
 * <p>The baseline is an {@code EVERYONE WRITE} grant with {@code grant_origin = 'ROOT_BASELINE'} on
 * the root. The single point that decides non-propagation is {@code NodePermissionResolver}: the
 * grant is folded only when the node being resolved IS the target. A member therefore reads the root
 * ({@code 200}) and is denied the child that inherits from it ({@code 404} anti-oracle), until the
 * child carries a grant of its own.</p>
 *
 * <p><b>Mutation proof:</b> removing the node-local filter in {@code NodePermissionResolver.maxFor}
 * turns {@link #whenMemberReadsRoot_then200ButChildIs404()} red on the child assertion (the child
 * would resolve {@code 200} through the root baseline). The suite was exercised with that mutation and
 * the failure observed.</p>
 */
class RootBaselineScopeIT extends AbstractIT {

    private String member() {
        return bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");
    }

    @BeforeEach
    void seed() {
        seedSecureAclFixture();
        grantRootBaseline();
    }

    @Test
    @DisplayName("BE-05: a member reads the root (200) but not the inheriting child (404)")
    void whenMemberReadsRoot_then200ButChildIs404() throws Exception {
        mockMvc.perform(get("/internal/folders/" + FIXTURE_ROOT).header("Authorization", member()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER).header("Authorization", member()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("BE-05: the resolver applies the baseline on the root and ignores it on an ancestor")
    void whenResolverFolds_thenBaselineIsNodeLocal() {
        NodeSubject subject = new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of());

        assertThat(aclGate.load(subject, ResourceType.FOLDER, FIXTURE_ROOT, List.of()).level())
                .isEqualTo(PermissionLevel.WRITE);

        assertThat(aclGate.load(subject, ResourceType.FOLDER, FIXTURE_FOLDER,
                List.of(new PathNode(FIXTURE_ROOT, 0, false))).level())
                .as("the root baseline must not propagate to the child")
                .isNull();
    }

    @Test
    @DisplayName("BE-05: a child with its own grant is readable by that grant, never by the baseline")
    void whenChildHasOwnGrant_thenReadableByItsOwnGrant() throws Exception {
        grantDirect(FIXTURE_COMPANY, ResourceType.FOLDER, FIXTURE_FOLDER, FIXTURE_MEMBER_MEMBERSHIP,
                PermissionLevel.READ);

        mockMvc.perform(get("/internal/folders/" + FIXTURE_FOLDER).header("Authorization", member()))
                .andExpect(status().isOk());

        assertThat(aclGate.load(new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of()),
                ResourceType.FOLDER, FIXTURE_FOLDER, List.of(new PathNode(FIXTURE_ROOT, 0, false)))
                .sourceResourceId())
                .as("the winning grant is the child's own, not the root baseline")
                .isEqualTo(FIXTURE_FOLDER);
    }

    private void grantRootBaseline() {
        jdbcTemplate.update("INSERT INTO node_grant "
                        + "(company_id, resource_type, resource_id, subject_everyone, level, granted_by, grant_origin) "
                        + "VALUES (?, 'FOLDER', ?, TRUE, 2, NULL, 'ROOT_BASELINE')",
                FIXTURE_COMPANY, FIXTURE_ROOT);
    }
}
