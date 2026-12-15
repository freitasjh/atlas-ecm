package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import br.com.fusionlf.ecm.audit.impl.repository.AuditEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link AuditRecorder} adapter (COV-002): REQUIRED participation in the
 * caller's transaction, actor/IP enrichment, SHA-256 derivation and 7-year
 * retention -- any failure becomes {@link AuditUnavailableException} (503)
 * and rejects the caller's operation. Never async, never swallowed.
 * A direct call without an ambient transaction fails closed with 503 instead of
 * silently opening a private tx (ADR-002 section 3.1, batch 5.1): write paths must
 * already run inside the caller transaction; only the download path (section 3.4)
 * opens its own short tx before calling.
 */
@Service
public class AuditRecorderImpl implements AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(AuditRecorderImpl.class);

    private final AuditEventRepository repository;
    private final Clock clock;
    private final boolean trustedProxy;

    @Autowired
    public AuditRecorderImpl(AuditEventRepository repository,
                             @Value("${atlas.audit.trusted-proxy:false}") boolean trustedProxy) {
        this(repository, Clock.systemUTC(), trustedProxy);
    }

    /** Test seam: occurred_at lives in the injected clock, never in Instant.now(). */
    AuditRecorderImpl(AuditEventRepository repository, Clock clock, boolean trustedProxy) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.trustedProxy = trustedProxy;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditEventDraft draft) throws AuditUnavailableException {
        if (draft == null) {
            throw new AuditUnavailableException("Audit draft is required");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AuditUnavailableException(
                    "Audit recording requires an active transaction (ADR-002 section 3.1)");
        }
        try {
            AuditEventEntity entity = toEntity(draft);
            repository.save(entity);
            repository.flush();
        } catch (AuditUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            AuditUnavailableException unavailable = new AuditUnavailableException(
                    "Audit event persistence failed", e);
            log.error("audit_event record failed action={} companyId={}",
                    draft.action(), draft.companyId(), unavailable);
            throw unavailable;
        }
    }

    private AuditEventEntity toEntity(AuditEventDraft draft) {
        // Batch 7.1: the persisted resource company (draft override from the
        // result -- invite/accept token result, invite companyId, downloaded
        // document) WINS over the ambient context: the ambient value is null
        // on token/public paths and may belong to another scope (platform
        // tenant) on cross-tenant onboarding, which violated
        // fk_audit_event_company and answered 503. Actor/IP enrichment below
        // still comes from the ambient context (NULL honestly when absent).
        UUID companyId = draft.companyId();
        if (companyId == null) {
            companyId = CompanyContext.getCurrentCompanyId();
        }
        if (companyId == null) {
            throw new AuditUnavailableException(
                    "Audit companyId is required (no valid context and no draft override)");
        }
        OffsetDateTime occurredAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        String payload = draft.requestPayload() == null ? "" : draft.requestPayload();

        AuditEventEntity entity = new AuditEventEntity();
        entity.setEventId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setActorUserId(CompanyContext.getCurrentUserId());
        entity.setActorCompanyUserId(CompanyContext.getCurrentCompanyUserId());
        entity.setAction(draft.action().name());
        entity.setResourceType(draft.resourceType());
        entity.setResourceId(draft.resourceId());
        entity.setOutcome(draft.outcome());
        entity.setOccurredAt(occurredAt);
        entity.setCorrelationId(draft.correlationId());
        entity.setIdempotencyKey(draft.idempotencyKey());
        entity.setRequestFingerprint(sha256(String.join("|",
                draft.action().name(), companyId.toString(), draft.idempotencyKey(), payload)));
        entity.setPayloadHash(sha256(payload));
        entity.setClientIp(resolveClientIp());
        entity.setDetails(draft.details());
        entity.setRetentionUntil(occurredAt.plusYears(7));
        return entity;
    }

    private InetAddress resolveClientIp() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return null;
            }
            HttpServletRequest request = attrs.getRequest();
            String candidate = null;
            if (trustedProxy) {
                String forwarded = request.getHeader("X-Forwarded-For");
                if (forwarded != null && !forwarded.isBlank()) {
                    candidate = forwarded.split(",")[0].trim();
                }
            }
            if (candidate == null || candidate.isBlank()) {
                candidate = request.getRemoteAddr();
            }
            if (candidate == null || candidate.isBlank()) {
                return null;
            }
            return InetAddress.getByName(candidate.trim());
        } catch (ClassCastException | UnknownHostException e) {
            log.warn("audit_event client IP not resolvable; recording NULL", e);
            return null;
        }
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
