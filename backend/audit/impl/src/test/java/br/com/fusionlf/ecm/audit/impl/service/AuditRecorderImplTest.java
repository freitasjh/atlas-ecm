package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit gate for {@link AuditRecorderImpl} (COV-002, TDD-first): enrichment from
 * {@link CompanyContext} + remoteAddr, SHA-256 derivation, 7-year retention and
 * fail-closed 503. The repository is a Mockito mock (house stack: the repository
 * layer is integration-tested and AbstractRepository's generic-superclass cast
 * makes a heredity fake unconstructible); the recorder under test is the real impl.
 */
@ExtendWith(MockitoExtension.class)
class AuditRecorderImplTest {

    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID COMPANY_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID RESOURCE_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-17T10:15:30Z");
    private static final Pattern SHA_256 = Pattern.compile("^[a-f0-9]{64}$");

    @Mock
    private AuditEventRepository repository;

    private static AuditEventDraft draft(UUID companyId) {
        return new AuditEventDraft(
                AuditAction.DOCUMENT_CREATED, "DOCUMENT", RESOURCE_ID,
                AuditOutcome.SUCCESS, UUID.randomUUID(), "create-doc-1",
                "{\"title\":\"contrato\"}", "{\"source\":\"web\"}", companyId);
    }

    private AuditRecorderImpl recorder(boolean trustedProxy) {
        Clock clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        return new AuditRecorderImpl(repository, clock, trustedProxy);
    }

    @BeforeEach
    void activateTransaction() {
        // Batch 5.1 (orange-3): recorder fails closed without ambient tx, so happy-path
        // units simulate the caller transaction the services always run in.
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    private AuditEventEntity captureSaved() {
        ArgumentCaptor<AuditEventEntity> captor = ArgumentCaptor.forClass(AuditEventEntity.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private static void bindRequest(String remoteAddr, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.clear();
        CompanyContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("context set: 1 row enriched with actor, remoteAddr, hashes and +7y retention")
    void whenContextSet_thenEnrichedRowPersisted() throws Exception {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of("COMPANY_ADMIN"));
        bindRequest("198.51.100.23", null);

        recorder(false).record(draft(null));

        verify(repository).flush();
        AuditEventEntity row = captureSaved();
        assertThat(row.getEventId()).isNotNull();
        assertThat(row.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(row.getActorUserId()).isEqualTo(USER_ID);
        assertThat(row.getActorCompanyUserId()).isEqualTo(COMPANY_USER_ID);
        assertThat(row.getAction()).isEqualTo("DOCUMENT_CREATED");
        assertThat(row.getResourceType()).isEqualTo("DOCUMENT");
        assertThat(row.getResourceId()).isEqualTo(RESOURCE_ID);
        assertThat(row.getOutcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(row.getIdempotencyKey()).isEqualTo("create-doc-1");
        assertThat(row.getCorrelationId()).isNotNull();
        assertThat(row.getRequestFingerprint()).matches(SHA_256);
        assertThat(row.getPayloadHash()).matches(SHA_256);
        assertThat(row.getClientIp()).isEqualTo(InetAddress.getByName("198.51.100.23"));
        assertThat(row.getDetails()).isEqualTo("{\"source\":\"web\"}");
        OffsetDateTime occurredAt = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        assertThat(row.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(row.getRetentionUntil()).isEqualTo(occurredAt.plusYears(7));
    }

    @Test
    @DisplayName("forged XFF without trusted proxy: IP is remoteAddr, header ignored")
    void whenXffForgedWithoutProxy_thenRemoteAddrWins() throws Exception {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());
        bindRequest("203.0.113.9", "10.0.0.1, 198.51.100.1");

        recorder(false).record(draft(null));

        assertThat(captureSaved().getClientIp()).isEqualTo(InetAddress.getByName("203.0.113.9"));
    }

    @Test
    @DisplayName("trusted proxy configured: first XFF hop is honored")
    void whenTrustedProxy_thenFirstXffHopWins() throws Exception {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());
        bindRequest("203.0.113.9", "198.51.100.77, 10.0.0.1");

        recorder(true).record(draft(null));

        assertThat(captureSaved().getClientIp()).isEqualTo(InetAddress.getByName("198.51.100.77"));
    }

    @Test
    @DisplayName("no request bound: client_ip stays NULL, never fabricated")
    void whenNoRequest_thenClientIpNull() {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());

        recorder(false).record(draft(null));

        assertThat(captureSaved().getClientIp()).isNull();
    }

    @Test
    @DisplayName("no valid context (onboarding): draft companyId, honest NULL actors")
    void whenNoContext_thenDraftCompanyAndNullActors() {
        recorder(false).record(draft(COMPANY_ID));

        AuditEventEntity row = captureSaved();
        assertThat(row.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(row.getActorUserId()).isNull();
        assertThat(row.getActorCompanyUserId()).isNull();
    }

    @Test
    @DisplayName("no context and no draft companyId: fail-closed 503, nothing saved")
    void whenNoCompanyAnywhere_thenUnavailable() {
        assertThatThrownBy(() -> recorder(false).record(draft(null)))
                .isInstanceOf(AuditUnavailableException.class)
                .satisfies(error -> assertThat(((AuditUnavailableException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("null draft: fail-closed 503, nothing saved")
    void whenDraftNull_thenUnavailable() {
        assertThatThrownBy(() -> recorder(false).record(null))
                .isInstanceOf(AuditUnavailableException.class);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("no ambient transaction: fail-closed 503, nothing saved (no private tx)")
    void whenNoTransaction_thenUnavailable503() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());

        assertThatThrownBy(() -> recorder(false).record(draft(null)))
                .isInstanceOf(AuditUnavailableException.class)
                .satisfies(error -> assertThat(((AuditUnavailableException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("repository failure on save: 503 with cause, never swallowed")
    void whenRepositoryFails_thenUnavailable503() {
        IllegalStateException boom = new IllegalStateException("constraint exploded");
        doThrow(boom).when(repository).save(any(AuditEventEntity.class));
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());

        assertThatThrownBy(() -> recorder(false).record(draft(null)))
                .isInstanceOf(AuditUnavailableException.class)
                .satisfies(error -> {
                    assertThat(((AuditUnavailableException) error).getHttpStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(boom);
                });
    }

    @Test
    @DisplayName("repository failure on flush: 503 with cause (constraints fire at flush)")
    void whenFlushFails_thenUnavailable503() {
        IllegalStateException boom = new IllegalStateException("23514 check violation");
        doReturn(null).when(repository).save(any(AuditEventEntity.class));
        doThrow(boom).when(repository).flush();
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of());

        assertThatThrownBy(() -> recorder(false).record(draft(null)))
                .isInstanceOf(AuditUnavailableException.class)
                .satisfies(error -> assertThat(error.getCause()).isSameAs(boom));
    }

    @Test
    @DisplayName("record is @Transactional(REQUIRED): joins the caller tx, never owns one")
    void whenInspected_thenRequiredPropagation() throws NoSuchMethodException {
        Method record = AuditRecorderImpl.class.getMethod("record", AuditEventDraft.class);
        var transactional = record.getAnnotation(org.springframework.transaction.annotation.Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.propagation())
                .isEqualTo(org.springframework.transaction.annotation.Propagation.REQUIRED);
    }

    @Test
    @DisplayName("repository mutators inherited from AbstractRepository are refused")
    void whenRepositoryMutated_thenUnsupported() {
        AuditEventRepository real = new AuditEventRepository();
        AuditEventEntity row = new AuditEventEntity();

        assertThatThrownBy(() -> real.delete(row))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> real.update(row))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(real::deleteAll)
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> real.deleteById(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
