package br.com.fusionlf.ecm.bootstrap.it.retention;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.exception.AuditErasureException;
import br.com.fusionlf.ecm.audit.api.service.AuditErasurePort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunPort;
import br.com.fusionlf.ecm.audit.api.service.RetentionRunView;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventPurgeRepository;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.bootstrap.it.TestAuthHelper;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import br.com.fusionlf.ecm.document.api.port.DocumentPurgePort;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.InviteNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.InvalidCredentialsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.service.AuthService;
import br.com.fusionlf.ecm.identity.api.service.AuthResult;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.identity.api.service.ErasurePreview;
import br.com.fusionlf.ecm.identity.api.service.ErasureResult;
import br.com.fusionlf.ecm.identity.api.service.UserErasureService;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.identity.impl.infra.auth.LocalAuthenticationProvider;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-11 / ADR-002 (LG-008 + LG-009): {@code LgpdErasureIT} — prova executável (a)–(g) de
 * SPEC-002 §9 e ADR-002 §8, no caminho real (Testcontainers PostgreSQL 16 + Flyway JVM,
 *Base {@link AbstractIT}). A trilha {@code audit_event}/{@code acl_audit_*} NÃO é
 * mutada pelo erasure; só o {@code client_ip} é zerado, estritamente dentro da janela
 * auditada do ADR-001 e pelo predicado duplo (actor_user_id OU actor_company_user_id).
 *
 * <p>HTTP flows usam JWTs reais ({@code TokenIssuer} via {@code TestAuthHelper}) com
 * {@code PLATFORM_ADMIN} sem company claim — a superfície de erasure é GLOBAL por desenho;
 * os demais cenários usam beans de serviço reais. O único spy é {@link AuditErasurePort}
 * para a retomada D-D (§8.3): a 1ª chamada executa a janela real e levanta uma falha
 * parcial com o progresso verdadeiro, a 2ª retoma só o IP restante.</p>
 *
 * <p>{@code @AfterEach} limpa CompanyContext e restaura papéis/ownership (se algum
 * cenário de janela os alterar) — o container é compartilhado com o resto da suíte.</p>
 */
class LgpdErasureIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("c1100000-0000-4000-8000-000000000001");
    private static final UUID ROOT = UUID.fromString("c1100000-0000-4000-8000-000000000002");
    private static final UUID FOLDER = UUID.fromString("c1100000-0000-4000-8000-000000000003");
    private static final UUID SUBJECT = UUID.fromString("c1100000-0000-4000-8000-000000000010");
    private static final UUID MEMBERSHIP = UUID.fromString("c1100000-0000-4000-8000-000000000030");
    private static final UUID ADMIN_A = UUID.fromString("c1100000-0000-4000-8000-000000000041");
    private static final UUID ADMIN_B = UUID.fromString("c1100000-0000-4000-8000-000000000042");

    private static final String REAL_EMAIL = "lgpd-titular-real@example.invalid";
    private static final String REAL_NAME = "Titular Real LGPD";
    private static final String REAL_USERNAME = "lgpd-titular-real";

    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;
    @Autowired private UserErasureService userErasureService;
    @Autowired private AuditErasurePort auditErasurePort;
    @Autowired private RetentionRunPort retentionRunPort;
    @Autowired private CompanyUserService companyUserService;
    @Autowired private AuthService authService;
    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private LocalAuthenticationProvider localAuthenticationProvider;
    @Autowired private DocumentPurgePort documentPurgePort;
    @Autowired private ContentStorage contentStorage;
    @Autowired private AuditEventPurgeRepository auditGateway;

    @MockitoSpyBean private AuditErasurePort spiedAuditErasurePort;

    private ListAppender<ILoggingEvent> logAppender;
    private Logger serviceLogger;
    private int auditKeySeq;

    @BeforeEach
    void seedSubject() {
        resetDatabase();
        auditKeySeq = 0;
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY, "LGPD Fixture Company", "LGPD Fixture Company", "90000000000110",
                "lgpd-fixture-company", "lgpd-fixture-company@example.invalid");
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                        + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                        + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                        + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                ROOT, COMPANY, "/" + ROOT + "/");
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Fixture', ?, 1, TRUE)",
                FOLDER, COMPANY, ROOT, "/" + ROOT + "/" + FOLDER + "/");
        insertSubjectUser();
        // Platform admins act only via JWT, but invite/createDirect* stamp an invited_by FK to
        // app_user — seed them so those flows are not blocked by the FK.
        insertAdminUser(ADMIN_A, "lgpd-admin-a@example.invalid", "Platform Admin A");
        insertAdminUser(ADMIN_B, "lgpd-admin-b@example.invalid", "Platform Admin B");
        insertMembership(MEMBERSHIP, SUBJECT, "ACTIVE");
        captureLogs();
        restoreSpyDefaults();
    }

    @AfterEach
    void restoreContextAndRoles() {
        if (logAppender != null && serviceLogger != null) {
            serviceLogger.detachAppender(logAppender);
            logAppender.stop();
        }
        CompanyContext.clear();
        // This IT never changes function ownership or creates roles (unlike the ADR-001 tripé IT).
        restoreSpyDefaults();
    }

    /**
     * Spring resets the shared {@code @MockitoSpyBean} after every test method — including methods
     * of other IT classes that share this Spring context — and {@code Mockito.reset()} drops the
     * CALLS_REAL_METHODS default answer. Re-stub every port method the service calls so a hollow
     * spy never yields a null lock handle (false 409) or a no-op IP window.
     */
    private void restoreSpyDefaults() {
        Mockito.reset(spiedAuditErasurePort);
        doAnswer(invocation -> invocation.callRealMethod())
                .when(spiedAuditErasurePort).tryAcquireLock();
        doAnswer(invocation -> invocation.callRealMethod())
                .when(spiedAuditErasurePort).eraseClientIpLocked(any(), any(), any());
    }

    // ==================================================================
    // (a) trilha intacta; (b) tombstone campo a campo; (c) atores inalterados
    // ==================================================================

    @Test
    @DisplayName("(a)(b)(c): erasure mantém contagem/atores da trilha, tombstone campo a campo, CHECK textual e zero PII")
    void a_b_c_whenErasing_thenTrailIntactAndTombstoneComplete() {
        long before = countRows("audit_event");
        UUID actorRow = insertAuditEvent(SUBJECT, MEMBERSHIP, "203.0.113.10", "{}");
        UUID membershipRow = insertAuditEvent(UUID.randomUUID(), MEMBERSHIP, "203.0.113.11", "{}");
        UUID bothRow = insertAuditEvent(SUBJECT, MEMBERSHIP, "203.0.113.12", "{\"k\":\"v\"}");
        UUID bystanderRow = insertAuditEvent(UUID.randomUUID(), UUID.randomUUID(), "198.51.100.9", "{}");
        seedAclAuditEvent();
        String tombstoneEmail = "erased+" + SUBJECT + "@removed.invalid";

        ErasureResult result = executeErasureViaService();

        // (a) contagem idêntica — erasure nunca DELETE da trilha
        assertThat(countRows("audit_event")).as("trail row count unchanged").isEqualTo(before + 4);
        assertThat(result.status()).isEqualTo("COMPLETED");

        // (b) tombstone campo a campo
        assertThat(jdbcTemplate.queryForObject("SELECT email FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo(tombstoneEmail);
        assertThat(jdbcTemplate.queryForObject("SELECT username FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("[titular removido]");
        assertThat(jdbcTemplate.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("ERASED");
        assertThat(userRepository.findById(SUBJECT).orElseThrow().getGlobalStatus())
                .as("status legível via enum sem explodir")
                .isEqualTo(UserStatus.ERASED);
        String constrDef = jdbcTemplate.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_app_user_status' "
                        + "AND conrelid = 'app_user'::regclass", String.class);
        assertThat(constrDef).as("CHECK textual prova do enum (D-I)").contains("'ERASED'");

        assertThat(countTextOccurrences("SELECT email FROM app_user", REAL_EMAIL)).isZero();
        assertThat(countTextOccurrences("SELECT name FROM app_user", REAL_NAME)).isZero();
        assertThat(countTextOccurrences("SELECT details::text FROM audit_event", REAL_EMAIL)).isZero();
        assertThat(countTextOccurrences("SELECT details::text FROM audit_event", REAL_NAME)).isZero();
        assertThat(countTextOccurrences("SELECT subject_metadata::text FROM acl_audit_event", REAL_EMAIL)).isZero();
        assertThat(countTextOccurrences("SELECT subject_metadata::text FROM acl_audit_event", REAL_NAME)).isZero();
        assertThat(logLines()).as("nenhum log da operação contém email/nome reais").noneSatisfy(line ->
                assertThat(line).contains(REAL_EMAIL, REAL_NAME));

        // (c) atores inalterados — nenhum NULL retroativo
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_user_id FROM audit_event WHERE event_id = ?", UUID.class, actorRow)).isEqualTo(SUBJECT);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_company_user_id FROM audit_event WHERE event_id = ?", UUID.class, membershipRow))
                .isEqualTo(MEMBERSHIP);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_user_id FROM audit_event WHERE event_id = ?", UUID.class, bothRow)).isEqualTo(SUBJECT);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_user_id FROM audit_event WHERE event_id = ?", UUID.class, bystanderRow))
                .isNotNull().isNotEqualTo(SUBJECT);
    }

    // ==================================================================
    // (d) client_ip: fora da janela negado; dentro só predicado duplo
    // ==================================================================

    @Test
    @DisplayName("(d): fora da janela UPDATE 42501 por role restrito e função P0001; dentro só predicado duplo muda; ramo actor-only sem memberships")
    void d_whenErasingIp_thenOnlyDoublePredicateInsideWindowAndActorOnlySafe() {
        UUID subjectRow = insertAuditEvent(SUBJECT, UUID.randomUUID(), "203.0.113.20", "{}");
        UUID membershipOnlyRow = insertAuditEvent(UUID.randomUUID(), MEMBERSHIP, "203.0.113.21", "{}");
        UUID bothRow = insertAuditEvent(SUBJECT, MEMBERSHIP, "203.0.113.22", "{}");
        UUID bystanderRow = insertAuditEvent(UUID.randomUUID(), UUID.randomUUID(), "198.51.100.20", "{}");

        // Fora da janela: trigger habilitado ⇒ função levanta P0001; role restrito sem UPDATE ⇒ 42501.
        assertSqlState("P0001", () -> auditGateway.eraseAuditClientIpBatch(
                        SUBJECT, new UUID[]{MEMBERSHIP}, 500),
                "erase fora da janela deve ser recusado pelo trigger append-only");
        assertRestrictedSqlState("42501",
                "UPDATE audit_event SET client_ip = NULL WHERE event_id = '" + subjectRow + "'",
                "UPDATE direto por role restrito fora da janela deve ser 42501");
        assertThat(clientIpOf(subjectRow)).as("nada foi zerado fora da janela").isNotNull();
        assertThat(countRows("audit_event")).isEqualTo(4);

        // Dentro da janela via porta (execute chama a porta): só as 3 linhas do predicado duplo.
        executeErasureViaService();

        assertThat(clientIpOf(subjectRow)).isNull();
        assertThat(clientIpOf(membershipOnlyRow)).isNull();
        assertThat(clientIpOf(bothRow)).isNull();
        assertThat(clientIpOf(bystanderRow)).as("ator alheio preserva o IP").isNotNull();
        assertThat(countRows("audit_event")).as("erasure de IP é UPDATE, nunca DELETE").isEqualTo(4);
        assertTriggerEnabled();

        // Ramo actor-only: titular SEM memberships casa só pelo actor_user_id.
        UUID loneSubject = UUID.randomUUID();
        insertSubjectUserWithId(loneSubject, "lgpd-lone@example.invalid", "Lone Subject", "lgpd-lone");
        UUID loneOwn = insertAuditEvent(loneSubject, UUID.randomUUID(), "203.0.113.30", "{}");
        UUID loneOther = insertAuditEvent(UUID.randomUUID(), MEMBERSHIP, "198.51.100.30", "{}");
        long erased = auditErasurePort.eraseClientIp(loneSubject, List.of());
        assertThat(erased).as("actor-only: só a linha do próprio ator").isOne();
        assertThat(clientIpOf(loneOwn)).isNull();
        assertThat(clientIpOf(loneOther)).as("mesmo membership alheio não casa sem ator").isNotNull();
    }

    // ==================================================================
    // (e) idempotência + anti-ressurreição (D-H)
    // ==================================================================

    @Test
    @DisplayName("(e): re-erasure skip; login erased 401; accept de invite pendente 404 e segue ERASED; createDirect por id 403; email original cria NOVA identidade; email tombstone 403")
    void e_whenReerasuredAndResurrected_thenNoOpAndAllGuardsHold() {
        // 1º erasure
        executeErasureViaService();
        String tombstoneEmail = jdbcTemplate.queryForObject(
                "SELECT email FROM app_user WHERE id = ?", String.class, SUBJECT);

        // Re-erasure: skip registrado, nenhum campo volta, ip_rows = 0
        ErasurePreview preview = userErasureService.requestErasure(SUBJECT, ADMIN_A);
        assertThat(preview.alreadyErased()).isTrue();
        assertThat(preview.clientIpRowsToNull()).isZero();
        ErasureResult second = userErasureService.execute(preview.runId(), ADMIN_B);
        assertThat(second.alreadyErased()).isTrue();
        assertThat(second.clientIpRowsNulled()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT email FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo(tombstoneEmail);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("ERASED");

        // Login erased impossível — tanto no email tombstone (guarda ERASED) quanto no original (lookup-miss)
        assertThatThrownBy(() -> authService.login(tombstoneEmail, "RawPassword@123", COMPANY, "203.0.113.40"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> authService.login(REAL_EMAIL, "RawPassword@123", COMPANY, "203.0.113.40"))
                .isInstanceOf(InvalidCredentialsException.class);
        AuthResult authResult = localAuthenticationProvider.authenticate(tombstoneEmail, "RawPassword@123");
        assertThat(authResult.isAuthenticated()).isFalse();

        // Invite pendente PRÉ-erasure: criamos outro titular, convidamos, erased, accept ⇒ 404
        UUID invited = UUID.randomUUID();
        insertSubjectUserWithId(invited, "lgpd-invited@example.invalid", "Invited Before Erasure", "lgpd-invited");
        CompanyUserService.InviteResult invite = withPlatformContext(ADMIN_A, () ->
                companyUserService.invite(COMPANY, "lgpd-invited@example.invalid", "Invited Before Erasure",
                        List.of("COMPANY_MEMBER"), ADMIN_A));
        userErasureService.execute(
                userErasureService.requestErasure(invited, ADMIN_A).runId(), ADMIN_B);
        assertThatThrownBy(() -> companyUserService.accept(invite.rawToken(), "RawPassword@123"))
                .isInstanceOf(InviteNotFoundException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, invited))
                .isEqualTo("ERASED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE user_id = ? AND status = 'ACTIVE'", Integer.class, invited))
                .isZero();

        // createDirect por id sobre erased ⇒ 403 (usa titular SEM membership: o path valida
        // "já membro" antes da guarda ERASED; com SUBJECT isso mascararia a prova).
        UUID erasedNoMember = UUID.randomUUID();
        insertSubjectUserWithId(erasedNoMember, "lgpd-erased-nomember@example.invalid",
                "Erased No Member", "lgpd-erased-nomember");
        userErasureService.execute(
                userErasureService.requestErasure(erasedNoMember, ADMIN_A).runId(), ADMIN_B);
        assertThatThrownBy(() -> withPlatformContext(ADMIN_A, () ->
                companyUserService.createDirect(COMPANY, erasedNoMember, List.of("COMPANY_MEMBER"), ADMIN_A)))
                .isInstanceOf(UserInactiveException.class);

        // Endereçamento ao email tombstone literal ⇒ 403 (invite/createDirectMember defense-in-depth).
        // Use o titular SEM membership: o path valida "já membro por email" antes da guarda ERASED.
        String noMemberTombstone = jdbcTemplate.queryForObject(
                "SELECT email FROM app_user WHERE id = ?", String.class, erasedNoMember);
        assertThatThrownBy(() -> withPlatformContext(ADMIN_A, () ->
                companyUserService.invite(COMPANY, noMemberTombstone, "Whatever Name",
                        List.of("COMPANY_MEMBER"), ADMIN_A)))
                .isInstanceOf(UserInactiveException.class);
        assertThatThrownBy(() -> withPlatformContext(ADMIN_A, () ->
                companyUserService.createDirectMember(COMPANY, "Whatever Name", noMemberTombstone,
                        List.of("COMPANY_MEMBER"), ADMIN_A)))
                .isInstanceOf(UserInactiveException.class);

        // Re-registro com o email ORIGINAL ⇒ NOVA app_user ACTIVE, UUID distinto, tombstone intacto
        withPlatformContext(ADMIN_A, () -> companyUserService.createDirectMember(
                COMPANY, REAL_NAME, REAL_EMAIL, List.of("COMPANY_MEMBER"), ADMIN_A));
        UUID newId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE email = ?", UUID.class, REAL_EMAIL.toLowerCase());
        assertThat(newId).isNotNull().isNotEqualTo(SUBJECT);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, newId))
                .isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("[titular removido]");
        assertThat(jdbcTemplate.queryForObject("SELECT email FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo(tombstoneEmail);

        // update/block/unblock sobre erased ⇒ 403 sem efeito
        assertThatThrownBy(() -> withPlatformContext(ADMIN_A, () ->
                userService.update(SUBJECT, "Another Name", "another")))
                .isInstanceOf(UserInactiveException.class);
        assertThatThrownBy(() -> userService.blockGlobal(SUBJECT, "x"))
                .isInstanceOf(UserInactiveException.class);
        assertThatThrownBy(() -> userService.unblockGlobal(SUBJECT))
                .isInstanceOf(UserInactiveException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("ERASED");
    }

    // ==================================================================
    // (f) confirmação dupla: recusas no run, 2 administradores, retomada D-D
    // ==================================================================

    @Test
    @DisplayName("(f): request 200; same-admin 403 REJECTED; hash wrong 422 REJECTED; unknown run 404 sem reject; tenant-admin 403; 2 admins 200 COMPLETED")
    void f_whenDoubleConfirmViaHttp_thenRefusalsAndCompletion() throws Exception {
        String hash = requestViaHttp(ADMIN_A, SUBJECT);
        UUID runId = lastRunId;

        // same admin ⇒ 403 + run REJECTED/SAME_ADMIN
        confirmViaHttp(ADMIN_A, SUBJECT, runId, hash).andExpect(status().isForbidden());
        assertRunField(runId, "status", "REJECTED");
        assertRunJson(runId, "rejection_reason", "SAME_ADMIN");

        // hash divergente ⇒ 422 + run REJECTED/HASH_MISMATCH (novo request para novo run)
        String hash2 = requestViaHttp(ADMIN_A, SUBJECT);
        UUID run2 = lastRunId;
        confirmViaHttp(ADMIN_B, SUBJECT, run2, "f".repeat(64)).andExpect(status().isUnprocessableEntity());
        assertRunField(run2, "status", "REJECTED");
        assertRunJson(run2, "rejection_reason", "HASH_MISMATCH");

        // runId desconhecido ⇒ 404 SEM linha REJECTED nova
        long runsBefore = countRows("retention_purge_run");
        confirmViaHttp(ADMIN_B, SUBJECT, UUID.randomUUID(), hash2).andExpect(status().isNotFound());
        assertThat(countRows("retention_purge_run")).isEqualTo(runsBefore);

        // tenant-admin em ambos os endpoints ⇒ 403 (USER_ERASE adminOnly)
        mockMvc.perform(post("/internal/users/{userId}/erasure-requests", SUBJECT)
                        .header("Authorization", bearerForCompany(ADMIN_B, COMPANY, "COMPANY_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/internal/users/{userId}/erasure-requests/{runId}/confirm", SUBJECT, run2)
                        .header("Authorization", bearerForCompany(ADMIN_B, COMPANY, "COMPANY_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmationHash\":\"" + hash2 + "\"}"))
                .andExpect(status().isForbidden());

        // 2 PLATFORM_ADMIN distintos + hash ⇒ 200 COMPLETED
        String hash3 = requestViaHttp(ADMIN_A, SUBJECT);
        UUID run3 = lastRunId;
        confirmViaHttp(ADMIN_B, SUBJECT, run3, hash3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertRunField(run3, "status", "COMPLETED");
        assertRunField(run3, "company_id", null);
        assertRunJson(run3, "run_kind", "ERASURE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT requested_by FROM retention_purge_run WHERE run_id = ?", UUID.class, run3)).isEqualTo(ADMIN_A);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT approved_by FROM retention_purge_run WHERE run_id = ?", UUID.class, run3)).isEqualTo(ADMIN_B);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, SUBJECT))
                .isEqualTo("ERASED");
    }

    @Test
    @DisplayName("(f) D-D: janela falha após N lotes ⇒ 502 + FAILED/CLIENT_IP com progresso; re-confirm do mesmo run ⇒ 200 COMPLETED")
    void f_whenWindowPartiallyFails_then502ThenResume200() throws Exception {
        UUID row1 = insertAuditEvent(SUBJECT, MEMBERSHIP, "203.0.113.50", "{}");
        UUID row2 = insertAuditEvent(SUBJECT, MEMBERSHIP, "203.0.113.51", "{}");
        String hash = requestViaHttp(ADMIN_A, SUBJECT);
        UUID runId = lastRunId;

        AtomicBoolean failOnce = new AtomicBoolean(true);
        doAnswer(invocation -> {
            // F1/F2 contract: the service holds the advisory lock and calls the 3-arg port method.
            long erased = (Long) invocation.callRealMethod();
            if (failOnce.getAndSet(false)) {
                // progresso verdadeiro: a janela real já commitou as linhas; notifica falha com a contagem
                throw new AuditErasureException("injected partial window failure", erased);
            }
            return erased;
        }).when(spiedAuditErasurePort).eraseClientIpLocked(any(), any(), any());

        confirmViaHttp(ADMIN_B, SUBJECT, runId, hash).andExpect(status().isBadGateway());
        assertRunField(runId, "status", "FAILED");
        assertRunJson(runId, "failed_step", "CLIENT_IP");
        assertRunJsonNumber(runId, "client_ip_erased", 2L);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, SUBJECT))
                .as("tombstone commitado permanece após falha da janela").isEqualTo("ERASED");
        assertThat(clientIpOf(row1)).isNull();
        assertThat(clientIpOf(row2)).isNull();

        // re-confirm do MESMO run (mesmo hash) retoma só o IP restante (nada mais a eraser) ⇒ COMPLETED
        confirmViaHttp(ADMIN_B, SUBJECT, runId, hash)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertRunField(runId, "status", "COMPLETED");
        assertRunJsonNumber(runId, "client_ip_erased", 2L);
        assertThat(countRows("audit_event")).as("trilha intacta após retomada").isEqualTo(2);
    }

    // ==================================================================
    // (g) completion de conteúdo = purge físico do ADR-001
    // ==================================================================

    @Test
    @DisplayName("(g): documento autoral permanece; soft-deleted não conta como erasure; pós-purge físico referência não resolve viva")
    void g_whenErasing_thenContentOnlyClosesOnPhysicalPurge() {
        String authoredHash = "a".repeat(64);
        String deletedHash = "d".repeat(64);
        UUID authoredDoc = seedDocument(authoredHash, null, 1);
        UUID deletedDoc = seedDocument(deletedHash, "40 days", 0);

        executeErasureViaService();

        assertThat(documentExists(authoredDoc)).as("documento autoral permanece após erasure").isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at FROM documents WHERE id = ?", java.sql.Timestamp.class, deletedDoc))
                .as("soft-deleted segue soft-deleted — erasure não é completion de conteúdo")
                .isNotNull();

        OffsetDateTime now = OffsetDateTime.parse("2026-12-16T12:00:00Z");
        assertThat(documentPurgePort.countPurgable(now, COMPANY)).isOne();
        documentPurgePort.purgeDeletedBatch(now, COMPANY, 500);

        assertThat(documentExists(authoredDoc)).isTrue();
        assertThat(documentExists(deletedDoc)).as("purge físico removeu o documento soft-deleted").isFalse();
        assertThat(contentStorage.exists(COMPANY, COMPANY + "/" + deletedHash.substring(0, 2) + "/" + deletedHash))
                .as("referência de conteúdo pós-purge não resolve como viva (RF-07)").isFalse();
    }

    // ==================================================================
    // Helpers
    // ==================================================================

    private void insertSubjectUser() {
        insertSubjectUserWithId(SUBJECT, REAL_EMAIL, REAL_NAME, REAL_USERNAME);
    }

    private void insertAdminUser(UUID id, String email, String name) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                id, email, name);
    }

    private void insertSubjectUserWithId(UUID id, String email, String name, String username) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, username, name, password_hash, status) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                id, email.toLowerCase(), username, name, "$2a$10$notarealhashbutvalidformatxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
    }

    private void insertMembership(UUID membershipId, UUID userId, String status) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) VALUES (?, ?, ?, ?)",
                membershipId, COMPANY, userId, status);
    }

    /** Audit row with an actor_user_id/actor_company_user_id and an IP. details is anti-PII safe. */
    private UUID insertAuditEvent(UUID actorUserId, UUID actorCompanyUserId, String clientIp, String details) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO audit_event (event_id, company_id, actor_user_id, actor_company_user_id, "
                        + "action, resource_type, outcome, occurred_at, retention_until, correlation_id, "
                        + "idempotency_key, request_fingerprint, payload_hash, details, client_ip) "
                        + "VALUES (?, ?, ?, ?, 'DOCUMENT_UPLOADED', 'DOCUMENT', 'SUCCESS', "
                        + "now(), now() + INTERVAL '7 years', ?, ?, ?, ?, ?::jsonb, ?::inet) "
                        + "RETURNING event_id",
                UUID.class, UUID.randomUUID(), COMPANY, actorUserId, actorCompanyUserId,
                UUID.randomUUID(), "lgpd-key-" + (++auditKeySeq), "a".repeat(64), "b".repeat(64), details, clientIp);
    }

    /** One acl_audit_event row (C-10, untouched) so the subject_metadata PII scan is non-vacuous. */
    private void seedAclAuditEvent() {
        UUID op = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO acl_audit_operation (operation_id, company_id, actor_company_user_id, "
                        + "resource_type, resource_id, action, outcome, correlation_id, payload_hash, "
                        + "idempotency_key, request_fingerprint) VALUES (?, ?, ?, 'FOLDER', ?, "
                        + "'GRANT_REPLACE', 'SUCCESS', ?, ?, ?, ?)",
                op, COMPANY, MEMBERSHIP, FOLDER, UUID.randomUUID(), "c".repeat(64),
                "lgpd-acl-key", "d".repeat(64));
        jdbcTemplate.update("INSERT INTO acl_audit_event (event_id, operation_id, company_id, event_action, "
                        + "subject_type, subject_id, outcome, subject_metadata) "
                        + "VALUES (?, ?, ?, 'GRANT_ADDED', 'COMPANY_USER', ?, 'SUCCESS', '{}'::jsonb)",
                UUID.randomUUID(), op, COMPANY, MEMBERSHIP);
    }

    /** refCount = references contributed by this document AFTER soft-delete semantics: live 1, deleted 0. */
    private UUID seedDocument(String hash, String deletedDaysAgo, int refCount) {
        String contentsKey = COMPANY + "/" + hash.substring(0, 2) + "/" + hash;
        try {
            java.nio.file.Path blob = java.nio.file.Paths.get(
                    System.getProperty("java.io.tmpdir"), "atlas-storage",
                    COMPANY.toString(), hash.substring(0, 2), hash);
            java.nio.file.Files.createDirectories(blob.getParent());
            java.nio.file.Files.write(blob, ("bytes-" + hash).getBytes());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot seed blob fixture", e);
        }
        jdbcTemplate.update("INSERT INTO contents (company_id, content_hash, size_bytes, mime_type, storage_key, ref_count) "
                        + "VALUES (?, ?, 6, 'text/plain', ?, ?) ON CONFLICT (company_id, content_hash) "
                        + "DO UPDATE SET ref_count = contents.ref_count + EXCLUDED.ref_count",
                COMPANY, hash, contentsKey, refCount);
        UUID docId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, deleted_at, inherit_permissions) "
                        + "VALUES (?, ?, ?, ?, 'DRAFT', "
                        + (deletedDaysAgo == null ? "NULL" : "NOW() - INTERVAL '" + deletedDaysAgo + "'")
                        + ", FALSE)",
                docId, COMPANY, FOLDER, "LGPD doc " + hash.substring(0, 6));
        UUID versionId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO document_versions (id, document_id, version_number, content_hash, "
                        + "size_bytes, mime_type, storage_key, metadata_json, version_kind) "
                        + "VALUES (?, ?, 1, ?, 6, 'text/plain', ?, '{}'::jsonb, 'MINOR')",
                versionId, docId, hash, contentsKey);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?", versionId, docId);
        return docId;
    }

    private boolean documentExists(UUID id) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM documents WHERE id = ?", Integer.class, id) > 0;
    }

    private ErasureResult executeErasureViaService() {
        ErasurePreview preview = userErasureService.requestErasure(SUBJECT, ADMIN_A);
        return userErasureService.execute(preview.runId(), ADMIN_B);
    }

    private UUID lastRunId;

    private String requestViaHttp(UUID admin, UUID subject) throws Exception {
        String body = mockMvc.perform(post("/internal/users/{userId}/erasure-requests", subject)
                        .header("Authorization", platformBearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmationHash").exists())
                .andExpect(jsonPath("$.runId").exists())
                .andReturn().getResponse().getContentAsString();
        lastRunId = UUID.fromString(extract(body, "runId"));
        return extract(body, "confirmationHash");
    }

    private org.springframework.test.web.servlet.ResultActions confirmViaHttp(UUID admin, UUID subject,
                                                                               UUID runId, String hash) throws Exception {
        return mockMvc.perform(post("/internal/users/{userId}/erasure-requests/{runId}/confirm", subject, runId)
                .header("Authorization", platformBearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmationHash\":\"" + hash + "\"}"));
    }

    private String platformBearer(UUID userId) {
        return "Bearer " + new TestAuthHelper(tokenIssuer).token(
                userId, (UUID) null, (UUID) null, "PLATFORM_ADMIN");
    }

    private String bearerForCompany(UUID userId, UUID companyId, String role) {
        return new TestAuthHelper(tokenIssuer).bearer(userId, companyId, UUID.randomUUID(), role);
    }

    private static String extract(String json, String field) {
        String token = "\"" + field + "\":\"";
        int start = json.indexOf(token);
        assertThat(start).as("field %s present in %s", field, json).isGreaterThanOrEqualTo(0);
        int valueStart = start + token.length();
        return json.substring(valueStart, json.indexOf('"', valueStart));
    }

    private void assertRunField(UUID runId, String column, Object expected) {
        Object actual = jdbcTemplate.queryForObject(
                "SELECT " + column + " FROM retention_purge_run WHERE run_id = ?", Object.class, runId);
        assertThat(actual == null ? null : actual.toString()).isEqualTo(expected == null ? null : expected.toString());
    }

    private void assertRunJson(UUID runId, String key, String expected) {
        Object actual = jdbcTemplate.queryForObject(
                "SELECT counts->>? FROM retention_purge_run WHERE run_id = ?", Object.class, key, runId);
        assertThat(actual).isEqualTo(expected);
    }

    private void assertRunJsonNumber(UUID runId, String key, long expected) {
        Object actual = jdbcTemplate.queryForObject(
                "SELECT counts->>? FROM retention_purge_run WHERE run_id = ?", Object.class, key, runId);
        assertThat(((Number) Long.valueOf(String.valueOf(actual))).longValue()).isEqualTo(expected);
    }

    private long countRows(String table) {
        Long n = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return n == null ? 0L : n;
    }

    private String clientIpOf(UUID eventId) {
        return jdbcTemplate.queryForObject(
                "SELECT client_ip::text FROM audit_event WHERE event_id = ?", String.class, eventId);
    }

    private int countTextOccurrences(String select, String needle) {
        List<String> values = jdbcTemplate.queryForList(select, String.class);
        return (int) values.stream().filter(v -> v != null && v.contains(needle)).count();
    }

    private void captureLogs() {
        serviceLogger = (Logger) LoggerFactory.getLogger(
                br.com.fusionlf.ecm.identity.impl.service.UserErasureServiceImpl.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        serviceLogger.addAppender(logAppender);
    }

    private List<String> logLines() {
        return logAppender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private void assertTriggerEnabled() {
        String status = jdbcTemplate.queryForObject(
                "SELECT tgenabled FROM pg_trigger WHERE tgname = 'trg_audit_event_append_only' "
                        + "AND tgrelid = 'audit_event'::regclass", String.class);
        assertThat(status).as("append-only trigger re-enabled after window").isEqualTo("O");
    }

    private void assertRestrictedSqlState(String expectedState, String sql, String because) {
        assertSqlState(expectedState, () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE audit_event_writer");
            jdbcTemplate.execute(sql);
        }), because);
    }

    private static void assertSqlState(String expectedState,
                                       org.assertj.core.api.ThrowableAssert.ThrowingCallable action, String because) {
        assertThatThrownBy(action)
                .as(because)
                .isInstanceOf(DataAccessException.class)
                .satisfies(error -> {
                    SQLException sqlException = findSqlException(error);
                    assertThat((Object) sqlException).as("SQLSTATE present, got %s", error).isNotNull();
                    assertThat(sqlException.getSQLState()).isEqualTo(expectedState);
                });
    }

    private static SQLException findSqlException(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlException) {
                return sqlException;
            }
            if (current == current.getCause()) {
                break;
            }
        }
        return null;
    }

    private <T> T withPlatformContext(UUID userId, java.util.function.Supplier<T> action) {
        CompanyContext.set(COMPANY, userId, List.of("PLATFORM_ADMIN"));
        try {
            return action.get();
        } finally {
            CompanyContext.clear();
        }
    }
}
