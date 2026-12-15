package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-10 batch 6 / COV-010 (ADR-002 section 3.6): the {@code AUDIT_READ} query.
 * The company is never a client parameter: it always comes from the
 * {@code CompanyContext} of the actor. A foreign or nonexistent explicit
 * {@code resourceId} answers the same constant 404 body (anti-oracle); an actor
 * without {@code AUDIT_READ} answers 403 on every read; an empty tenant is a
 * legitimate 200. The forged-XFF case is proven through a real audited write
 * ({@code POST /internal/groups}) so the behavior of the recorder impl, not of
 * the test SQL, is what is asserted.
 */
class AuditQueryIT extends AbstractIT {

    private static final UUID COMPANY_B = UUID.fromString("c0100000-0000-4000-8000-000000000201");
    private static final UUID USER_B = UUID.fromString("c0100000-0000-4000-8000-000000000202");
    private static final UUID MEMBER_B = UUID.fromString("c0100000-0000-4000-8000-000000000203");
    private static final UUID RESOURCE_A = UUID.fromString("c0100000-0000-4000-8000-000000000204");
    private static final UUID RESOURCE_B = UUID.fromString("c0100000-0000-4000-8000-000000000205");
    private static final UUID UNKNOWN_RESOURCE = UUID.fromString("c0100000-0000-4000-8000-000000000299");
    private static final String NOT_FOUND_BODY = "{\"message\":\"Resource not found\",\"status\":404}";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeEach
    void seedTwoTenants() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Audit Query Tenant B", "Audit Query Tenant B", "90000000000088",
                "audit-query-tenant-b", "audit-query-tenant-b@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER_B, "audit-query-b@example.invalid", "Audit Query B");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER_B, COMPANY_B, USER_B);
    }

    @Test
    @DisplayName("COV-010 S1: tenant-admin with AUDIT_READ sees only own tenant, DESC, size capped at 100, envelope")
    void whenAdminQueries_thenOwnTenantDescCappedEnvelope() throws Exception {
        insertEvent(FIXTURE_COMPANY, "GROUP_CREATED", "GROUP", RESOURCE_A,
                FIXTURE_ADMIN_MEMBERSHIP, OffsetDateTime.now().minusMinutes(2), "cap-1");
        insertEvent(FIXTURE_COMPANY, "GROUP_UPDATED", "GROUP", RESOURCE_A,
                FIXTURE_ADMIN_MEMBERSHIP, OffsetDateTime.now().minusMinutes(1), "cap-2");
        insertEvent(FIXTURE_COMPANY, "GROUP_DELETED", "GROUP", RESOURCE_A,
                FIXTURE_ADMIN_MEMBERSHIP, OffsetDateTime.now(), "cap-3");
        insertEvent(COMPANY_B, "GROUP_CREATED", "GROUP", RESOURCE_B,
                MEMBER_B, OffsetDateTime.now(), "foreign-1");

        MvcResult result = mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].action").value("GROUP_DELETED"))
                .andExpect(jsonPath("$.content[2].action").value("GROUP_CREATED"))
                .andReturn();

        JsonNode body = MAPPER.readTree(result.getResponse().getContentAsString());
        List<String> resourceIds = new ArrayList<>();
        for (JsonNode item : body.path("content")) {
            resourceIds.add(item.path("resourceId").asText());
        }
        assertThat(resourceIds).containsOnly(
                RESOURCE_A.toString(), RESOURCE_A.toString(), RESOURCE_A.toString());
    }

    @Test
    @DisplayName("COV-010 S2a: actor without AUDIT_READ -> 403 on every read")
    void whenNoAuditRead_then403() throws Exception {
        insertEvent(FIXTURE_COMPANY, "GROUP_CREATED", "GROUP", RESOURCE_A,
                FIXTURE_ADMIN_MEMBERSHIP, OffsetDateTime.now(), "denied-1");

        mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_COMPANY, "COMPANY_MEMBER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/internal/audit/events").param("resourceId", RESOURCE_A.toString())
                        .header("Authorization", bearerForCompany(FIXTURE_COMPANY, "COMPANY_MEMBER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("COV-010 S2b: foreign resourceId and nonexistent resourceId answer byte-identical 404")
    void whenForeignOrUnknownResource_thenIdentical404() throws Exception {
        insertEvent(COMPANY_B, "GROUP_CREATED", "GROUP", RESOURCE_B,
                MEMBER_B, OffsetDateTime.now(), "antioracle-b");

        String foreign = mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("resourceId", RESOURCE_B.toString()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String unknown = mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("resourceId", UNKNOWN_RESOURCE.toString()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(foreign).isEqualTo(NOT_FOUND_BODY);
        assertThat(unknown).isEqualTo(NOT_FOUND_BODY);
        assertThat(foreign).isEqualTo(unknown);
    }

    @Test
    @DisplayName("COV-010 S3a: tenant without events -> 200 empty page")
    void whenTenantEmpty_then200Empty() throws Exception {
        mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(USER_B, COMPANY_B, MEMBER_B, "COMPANY_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    @DisplayName("COV-010 S3b: forged XFF without trusted-proxy -> clientIp is the remote address")
    void whenForgedXff_thenRecordedIpIsRemoteAddr() throws Exception {
        mockMvc.perform(post("/internal/groups")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Auditoria XFF\",\"code\":\"AUDIT-XFF\",\"description\":\"probe\"}")
                        .header("X-Forwarded-For", "198.51.100.23"))
                .andExpect(status().isCreated());

        String recordedIp = jdbcTemplate.queryForObject(
                "SELECT client_ip::text FROM audit_event WHERE action = 'GROUP_CREATED' AND company_id = ? "
                        + "ORDER BY occurred_at DESC LIMIT 1",
                String.class, FIXTURE_COMPANY);

        assertThat(recordedIp).isNotEqualTo("198.51.100.23");
        assertThat(recordedIp).isNotBlank();
    }

    @Test
    @DisplayName("COV-010 filters: resourceType/resourceId/actor/período narrow the page inside the tenant")
    void whenFilters_thenPageNarrowsInsideTenant() throws Exception {
        OffsetDateTime base = OffsetDateTime.now();
        insertEvent(FIXTURE_COMPANY, "GROUP_CREATED", "GROUP", RESOURCE_A,
                FIXTURE_ADMIN_MEMBERSHIP, base.minusMinutes(5), "filter-1");
        insertEvent(FIXTURE_COMPANY, "DOCUMENT_CREATED", "DOCUMENT", RESOURCE_B,
                FIXTURE_MEMBER_MEMBERSHIP, base.minusMinutes(1), "filter-2");

        mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("resourceType", "DOCUMENT")
                        .param("from", base.minusMinutes(3).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("DOCUMENT_CREATED"))
                .andExpect(jsonPath("$.content[0].resourceType").value("DOCUMENT"))
                .andExpect(jsonPath("$.content[0].actorUserId").value(FIXTURE_MEMBER_USER.toString()));

        mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("actorCompanyUserId", FIXTURE_ADMIN_MEMBERSHIP.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorCompanyUserId")
                        .value(FIXTURE_ADMIN_MEMBERSHIP.toString()));

        mockMvc.perform(get("/internal/audit/events")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .param("resourceId", RESOURCE_A.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].resourceId").value(RESOURCE_A.toString()));
    }

    private void insertEvent(UUID companyId, String action, String resourceType, UUID resourceId,
                             UUID actorCompanyUserId, OffsetDateTime occurredAt, String idempotencyKey) {
        UUID actorUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, actorCompanyUserId);
        jdbcTemplate.update("INSERT INTO audit_event "
                        + "(event_id, company_id, actor_user_id, actor_company_user_id, action, resource_type, "
                        + "resource_id, outcome, occurred_at, correlation_id, idempotency_key, "
                        + "request_fingerprint, payload_hash, client_ip, details, retention_until) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'SUCCESS', ?, ?, ?, ?, ?, '127.0.0.1', '{}'::jsonb, ?)",
                UUID.randomUUID(), companyId, actorUserId, actorCompanyUserId, action, resourceType,
                resourceId, occurredAt, UUID.randomUUID(), idempotencyKey,
                "a".repeat(64), "b".repeat(64), occurredAt.plusYears(7));
    }
}
