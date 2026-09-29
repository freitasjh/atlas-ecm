package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditService;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclAuditServiceImpl;
import br.com.fusionlf.ecm.accesscontrol.impl.service.AclRejectionAuditRecorder;
import br.com.fusionlf.ecm.accesscontrol.impl.service.PermissionApplicationServiceImpl;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.DeniedProjectionAssert;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.AopTestUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B8.1-fix etapa 3 (Y-2, OBRIGATÓRIO): the anti-oracle <strong>denial</strong> is fail-open with
 * respect to its own audit, while the <strong>mutation</strong> stays fail-closed.
 *
 * <p>{@code PermissionApplicationServiceImpl#assertSubjectsSameTenantAudited} used to let the failure
 * of the rejection audit escape: {@code AclAuditServiceImpl#recordInternal} converts any
 * {@code RuntimeException} into {@code AuditUnavailableException}, so a missing audit table turned the
 * anti-oracle {@code 404} into a {@code 503} - a second, distinguishable answer for the very same
 * denial, i.e. an oracle on the health of the audit subsystem, and a direct contradiction of the
 * javadoc that promises "the audit never answers the caller". The denial now degrades to the generic
 * {@code 404} and the audit failure stays in the structured log.</p>
 *
 * <p><strong>The mutation half keeps the opposite policy and is not touched.</strong> A grant whose
 * audit cannot be written must not be written, so it answers {@code 503}. That half is proved by
 * {@code PermissionApplicationServiceImplTest#whenAuditServiceIsUnavailable_then503WithoutMutation} and
 * end-to-end by {@code DeniedResponseProjectionIT} (which renames {@code acl_audit_event} away and
 * asserts the {@code 503}); this class therefore adds no second DDL failure for it, because repeating
 * the global {@code ALTER TABLE} would add the documented parallel-execution risk without adding
 * information.</p>
 *
 * <p><strong>No global DDL is used to inject the failure here either.</strong> A renamed table cannot
 * distinguish "the audit of the denial failed" from "the audit of the mutation failed", and it would
 * break every other test of the class. Instead a {@code @Primary} {@link AclRejectionAuditRecorder}
 * delegates to the real bean until a test flips a flag, so exactly one collaborator - the recorder of
 * the <em>rejection</em> - fails, and the mutation recorder stays the real one.</p>
 */
@Import(RejectionAuditUnavailableIT.FailingRejectionRecorder.class)
class RejectionAuditUnavailableIT extends AbstractIT {

    private static final UUID COMPANY_B = UUID.fromString("00000000-0000-0000-0000-000000000e01");
    private static final UUID USER_B = UUID.fromString("00000000-0000-0000-0000-000000000e02");
    private static final UUID MEMBER_B = UUID.fromString("00000000-0000-0000-0000-000000000e03");
    private static final String KEY = "rejection-audit-unavailable:";
    private static final String SUBJECT_CROSS_TENANT_ERROR = "ACL_SUBJECT_CROSS_TENANT";
    private static final String ANTI_ORACLE_BODY = "{\"message\":\"Resource not found\",\"status\":404}";

    @BeforeEach
    void seedForeignSubject() {
        seedSecureAclFixture();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY_B, "Tenant B Rejection", "Tenant B Rejection", "90000000000077",
                "tenant-b-rejection", "tenant-b-rejection@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                USER_B, "tenant-b-rejection@example.invalid", "Tenant B Rejection");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, 'ACTIVE')",
                MEMBER_B, COMPANY_B, USER_B);
    }

    @AfterEach
    void restoreRecorder() {
        FailingRejectionRecorder.FAILING.set(false);
    }

    /**
     * The control: with the recorder healthy the very same denial is audited. Without it the
     * assertions of {@link #whenTheRejectionAuditIsUnavailable_thenTheDenialStaysTheGeneric404AndWritesNothing()}
     * could pass for the wrong reason - a denial that never happened - so the class proves first that
     * the injected failure is the only difference between the two runs.
     */
    @Test
    @DisplayName("control: with the recorder healthy the same denial is audited as REJECTED")
    void whenTheRejectionRecorderIsHealthy_thenTheDenialIsAudited() throws Exception {
        String body = denyForeignSubject();

        assertThat(body).isEqualTo(ANTI_ORACLE_BODY);
        assertThat(rejectionErrorCodes(FIXTURE_COMPANY)).containsExactly(SUBJECT_CROSS_TENANT_ERROR);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Y-2: with the rejection audit unavailable the denial is still the generic 404, with no grant and no row")
    void whenTheRejectionAuditIsUnavailable_thenTheDenialStaysTheGeneric404AndWritesNothing(CapturedOutput output)
            throws Exception {
        Logger serviceLogger = (Logger) LoggerFactory.getLogger(PermissionApplicationServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);
        FailingRejectionRecorder.FAILING.set(true);
        try {
            String body = denyForeignSubject();

            // The status must not change: a 503 here would be a second, distinguishable answer for the
            // same denial, i.e. an oracle on the health of the audit subsystem.
            assertThat(body)
                    .as("the audit must never answer the caller, not even when it is unavailable")
                    .isEqualTo(ANTI_ORACLE_BODY);
            DeniedProjectionAssert.assertDeniedBodyIsClean(body,
                    FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);

            // The denial is still a denial: zero grant, and no half-written audit.
            assertThat(grantsOf(FIXTURE_COMPANY, FIXTURE_FOLDER)).isZero();
            assertThat(count("SELECT COUNT(*) FROM acl_audit_operation WHERE company_id = ?", FIXTURE_COMPANY))
                    .as("the rejection transaction rolled back in full, so no partial row may remain")
                    .isZero();
            assertThat(count("SELECT COUNT(*) FROM acl_audit_event WHERE company_id = ?", FIXTURE_COMPANY))
                    .isZero();
        } finally {
            FailingRejectionRecorder.FAILING.set(false);
            serviceLogger.detachAppender(appender);
            appender.stop();
        }

        List<ILoggingEvent> events = List.copyOf(appender.list);
        String logged = events.stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
        assertThat(logged)
                .as("the audit failure of the denial must stay traceable in the log (A09) - canary: if this "
                        + "is empty the failure is being swallowed silently, which is the defect of the "
                        + "mutation path, not a property of the denial path")
                .contains("acl_audit_rejection_unavailable")
                .contains(SUBJECT_CROSS_TENANT_ERROR)
                .contains("auditErrorCode=ACL_AUDIT_REJECTION_UNAVAILABLE");
        DeniedProjectionAssert.assertDeniedLogIsClean(logged,
                FIXTURE_MAIL_LOCAL_PART, FIXTURE_MAIL_DOMAIN);
        assertThat(output).doesNotContain("Caused by").doesNotContain("Traceback");
    }

    private String denyForeignSubject() throws Exception {
        return mockMvc.perform(put("/internal/folders/" + FIXTURE_FOLDER + "/permissions")
                        .header("Authorization", bearerForCompany(
                                FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(KEY + UUID.randomUUID(), manageGrant(MEMBER_B))))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
    }

    private int count(String sql, UUID... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, (Object[]) args);
        return value == null ? 0 : value;
    }

    private int grantsOf(UUID companyId, UUID resourceId) {
        return count("SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND resource_type = 'FOLDER' "
                + "AND resource_id = ?", companyId, resourceId);
    }

    private List<String> rejectionErrorCodes(UUID companyId) {
        return jdbcTemplate.queryForList(
                "SELECT error_code FROM acl_audit_operation WHERE company_id = ? AND outcome = 'REJECTED' "
                        + "ORDER BY occurred_at, operation_id", String.class, companyId);
    }

    private String manageGrant(UUID companyUserId) {
        return "{\"subjectType\":\"USER\",\"subjectUserId\":\"" + companyUserId
                + "\",\"permissions\":[\"READ\",\"WRITE\",\"DELETE\",\"MANAGE\"]}";
    }

    private String payload(String idempotencyKey, String... grants) {
        return "{\"idempotencyKey\":\"" + idempotencyKey + "\",\"confirmPublicExposure\":false"
                + ",\"grants\":[" + String.join(",", grants) + "]}";
    }

    /**
     * {@code @Primary} recorder that fails on demand. It is a subclass rather than an implementation
     * because {@code PermissionApplicationServiceImpl} depends on the concrete
     * {@link AclRejectionAuditRecorder} type, and a renamed table cannot fail only the rejection
     * recorder. The flag is static because the bean is a singleton shared with the production code
     * path; it is reset in a {@code finally} block and in {@code @AfterEach}, so a failing test can
     * neither make the next test pass nor fail it spuriously.
     *
     * <p>The delegation goes through {@link AopTestUtils#getTargetObject} on purpose. This override
     * inherits the {@code @Transactional(REQUIRES_NEW)} of the method it overrides (Spring resolves
     * the attribute through the class hierarchy), so the call is already inside its own transaction;
     * delegating to the <em>proxied</em> bean would open a second one and ask the pool for a third
     * connection - and the {@code it} profile caps the pool at two connections precisely because many
     * contexts share one container. The unproxied target runs inside the transaction this double
     * already opened, which is the same transaction the real recorder would have opened for itself.</p>
     */
    @TestConfiguration
    static class FailingRejectionRecorder {

        static final AtomicBoolean FAILING = new AtomicBoolean(false);

        @Bean
        @Primary
        AclRejectionAuditRecorder failingRejectionRecorder(
                @Qualifier("aclRejectionAuditRecorder") AclRejectionAuditRecorder delegate) {
            AclAuditService unreachable = new AclAuditService() {
                @Override
                public void record(AclAuditOperation operation, List<AclAuditEvent> events) {
                    throw new UnsupportedOperationException(
                            "the recorder of this test always delegates or fails, never writes");
                }
            };
            return new AclRejectionAuditRecorder(unreachable) {
                @Override
                public void record(AclAuditOperation operation, List<AclAuditEvent> events) {
                    if (FAILING.get()) {
                        throw new AclAuditServiceImpl.AuditUnavailableException("ACL audit transaction failed");
                    }
                    ((AclRejectionAuditRecorder) AopTestUtils.getTargetObject(delegate)).record(operation, events);
                }
            };
        }
    }
}
