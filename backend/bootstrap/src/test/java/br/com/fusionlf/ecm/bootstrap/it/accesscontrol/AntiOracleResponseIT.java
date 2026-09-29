package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AntiOracleResponseIT extends AbstractIT {

    private static final UUID OTHER_COMPANY = UUID.fromString("b0000000-0000-4000-8000-000000000099");

    @BeforeEach
    void seedUnreadableResource() {
        seedSecureAclFixture();
        jdbcTemplate.update("DELETE FROM node_grant WHERE company_id = ? AND resource_type = 'DOCUMENT' "
                        + "AND resource_id = ? AND subject_user_id = ?",
                FIXTURE_COMPANY, FIXTURE_DRAFT, FIXTURE_MEMBER_MEMBERSHIP);
    }

    @Test
    void whenNoReadAndMissingResource_thenResponsesHaveSameAntiOracleShape() throws Exception {
        String member = bearerForCompany(FIXTURE_MEMBER_USER, FIXTURE_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        assertGeneric404(member, "/internal/documents/" + FIXTURE_DRAFT);
        assertGeneric404(member, "/internal/documents/" + UUID.randomUUID());
    }

    @Test
    void whenCrossTenantAndMissingResource_thenResponsesHaveSameAntiOracleShape() throws Exception {
        String otherTenant = bearerForCompany(FIXTURE_MEMBER_USER, OTHER_COMPANY,
                FIXTURE_MEMBER_MEMBERSHIP, "COMPANY_MEMBER");

        assertGeneric404(otherTenant, "/internal/documents/" + FIXTURE_DRAFT);
        assertGeneric404(otherTenant, "/internal/documents/" + UUID.randomUUID());
    }

    private void assertGeneric404(String bearer, String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }
}
