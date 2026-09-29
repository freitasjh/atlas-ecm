package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NoReadAccessIT extends AbstractIT {

    @BeforeEach
    void seedWithoutMemberRead() {
        seedSecureAclFixture();
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);
    }

    @Test
    void whenDocumentHasNoRead_thenDetailListVersionAndDownloadAre404() throws Exception {
        String bearer = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/versions")
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/versions/1")
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/content")
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test
    void whenMembershipIsBlockedOrRemoved_thenRequireReturnsGeneric404() {
        NodeSubject subject = new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of());

        jdbcTemplate.update("UPDATE company_user SET status = 'BLOCKED' WHERE id = ?",
                FIXTURE_MEMBER_MEMBERSHIP);
        assertGeneric404(() -> aclGate.require(subject, ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(), PermissionLevel.READ));

        jdbcTemplate.update("UPDATE company_user SET status = 'REMOVED' WHERE id = ?",
                FIXTURE_MEMBER_MEMBERSHIP);
        assertGeneric404(() -> aclGate.require(subject, ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(), PermissionLevel.READ));
    }

    @Test
    void whenMembershipIsMissing_thenRequireReturnsGeneric404() {
        NodeSubject subject = new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of());
        jdbcTemplate.update("DELETE FROM company_user WHERE id = ?", FIXTURE_MEMBER_MEMBERSHIP);

        assertGeneric404(() -> aclGate.require(subject, ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(), PermissionLevel.READ));
    }

    @Test
    void whenReadConfirmedButManageMissing_thenRequireReturns403() {
        NodeSubject subject = new NodeSubject(FIXTURE_COMPANY, FIXTURE_MEMBER_MEMBERSHIP, List.of());
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, subject_user_id, level) "
                        + "VALUES (?, 'DOCUMENT', ?, ?, 1)",
                FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);

        assertThatThrownBy(() -> aclGate.require(subject, ResourceType.DOCUMENT, FIXTURE_DRAFT,
                List.of(), PermissionLevel.MANAGE))
                .isInstanceOfSatisfying(BaseException.class,
                        error -> assertThat(error.getHttpStatus().value()).isEqualTo(403));
    }

    private void assertGeneric404(ThrowingRunnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BaseException.class, error -> {
                    org.assertj.core.api.Assertions.assertThat(error.getHttpStatus().value()).isEqualTo(404);
                    org.assertj.core.api.Assertions.assertThat(error.getMessage()).isEqualTo("Resource not found");
                });
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Throwable;
    }
}
