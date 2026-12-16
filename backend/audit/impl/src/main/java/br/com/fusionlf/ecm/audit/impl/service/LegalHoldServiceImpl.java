package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.exception.LegalHoldException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldPlaceCommand;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldService;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldView;
import br.com.fusionlf.ecm.audit.impl.entity.LegalHoldEntity;
import br.com.fusionlf.ecm.audit.impl.repository.LegalHoldRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@link LegalHoldService} adapter (RT-004): REQUIRED participation in the
 * caller's transaction, so the {@link AuditRecorder} (fail-closed without tx)
 * writes the {@code LEGAL_HOLD_PLACED}/{@code LEGAL_HOLD_RELEASED} line in the
 * SAME tx as the hold row -- a recorder failure rolls the placement/release
 * back with it, never the reverse.
 *
 * <p>Actor ({@code placed_by}/{@code released_by}) always comes from
 * {@link CompanyContext} (user + companyUser), never from the command: a
 * fabricated actor would destroy the hold's probative value. Tenant scoping is
 * the frozen matrix of SPEC section 3: tenant-wide (3 targets null) is
 * PLATFORM_ADMIN-only; a directed hold requires the context tenant, or an
 * explicit {@code companyId} for a platform actor; a foreign target by a
 * non-platform actor answers the constant anti-oracle 404
 * ({@link LegalHoldException.Reason#CROSS_TENANT}). Expired-but-unreleased
 * holds never reach this service as a refusal: the SQL active predicate
 * ({@code released_at IS NULL AND (expires_at IS NULL OR expires_at > now())})
 * governs purging, and here an expired hold simply releases normally.
 */
@Service
public class LegalHoldServiceImpl implements LegalHoldService {

    /** Constant anti-oracle message: foreign and nonexistent holds answer identically. */
    static final String NOT_FOUND_MESSAGE = "Resource not found";

    private static final String AUDIT_RESOURCE_TYPE = "LEGAL_HOLD";
    private static final Pattern RESOURCE_TYPE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{0,63}$");

    private final LegalHoldRepository repository;
    private final AuditRecorder auditRecorder;
    private final Clock clock;

    @Autowired
    public LegalHoldServiceImpl(LegalHoldRepository repository, AuditRecorder auditRecorder) {
        this(repository, auditRecorder, Clock.systemUTC());
    }

    /** Test seam: placed_at/released_at and the expiry check live in the injected clock. */
    LegalHoldServiceImpl(LegalHoldRepository repository, AuditRecorder auditRecorder, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public LegalHoldView place(LegalHoldPlaceCommand command) throws LegalHoldException {
        if (command == null) {
            throw new DomainException("Legal hold place command is required");
        }
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        UUID actorUserId = requireActor();
        UUID companyId = resolveTargetCompany(command.companyId());
        validateShape(command);
        validateReason(command.reason());
        validateExpiry(command.expiresAt(), now);
        if (isTenantWide(command) && !CompanyContext.isPlatformAdmin()) {
            throw new LegalHoldException("Tenant-wide legal hold requires PLATFORM_ADMIN",
                    LegalHoldException.Reason.TENANT_WIDE_REQUIRES_PLATFORM_ADMIN);
        }

        LegalHoldEntity entity = new LegalHoldEntity();
        entity.setHoldId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setResourceType(command.resourceType());
        entity.setResourceId(command.resourceId());
        entity.setDocumentTypeId(command.documentTypeId());
        entity.setReason(command.reason().trim());
        entity.setPlacedBy(actorUserId);
        entity.setPlacedAt(now);
        entity.setExpiresAt(command.expiresAt());

        LegalHoldEntity saved = repository.save(entity);
        recordAudit(AuditAction.LEGAL_HOLD_PLACED, saved, details(saved, isTenantWide(command)));
        return toView(saved);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public LegalHoldView release(UUID holdId) throws LegalHoldException {
        if (holdId == null) {
            throw new LegalHoldException(NOT_FOUND_MESSAGE, LegalHoldException.Reason.CROSS_TENANT);
        }
        Optional<LegalHoldEntity> found = repository.findById(holdId);
        if (found.isEmpty()) {
            throw new LegalHoldException(NOT_FOUND_MESSAGE, LegalHoldException.Reason.CROSS_TENANT);
        }
        LegalHoldEntity existing = found.get();
        if (!CompanyContext.isPlatformAdmin()
                && !existing.getCompanyId().equals(CompanyContext.getCurrentCompanyId())) {
            throw new LegalHoldException(NOT_FOUND_MESSAGE, LegalHoldException.Reason.CROSS_TENANT);
        }
        if (isTenantWide(existing) && !CompanyContext.isPlatformAdmin()) {
            throw new LegalHoldException("Tenant-wide legal hold requires PLATFORM_ADMIN",
                    LegalHoldException.Reason.TENANT_WIDE_REQUIRES_PLATFORM_ADMIN);
        }
        if (existing.getReleasedAt() != null) {
            throw new LegalHoldException("Legal hold already released",
                    LegalHoldException.Reason.ALREADY_RELEASED);
        }
        UUID actorUserId = requireActor();

        existing.setReleasedAt(OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        existing.setReleasedBy(actorUserId);
        LegalHoldEntity saved = repository.update(existing);
        recordAudit(AuditAction.LEGAL_HOLD_RELEASED, saved, details(saved, isTenantWide(saved)));
        return toView(saved);
    }

    /**
     * Target tenant of a placement: the explicit {@code companyId} when present,
     * else the context tenant. A foreign explicit value (or no context tenant at
     * all) by a non-platform actor is the same anti-oracle 404; a platform actor
     * with no company anywhere has no tenant to target and is a domain rejection.
     */
    private UUID resolveTargetCompany(UUID requestedCompanyId) {
        UUID contextCompanyId = CompanyContext.getCurrentCompanyId();
        if (requestedCompanyId == null) {
            if (contextCompanyId != null) {
                return contextCompanyId;
            }
            if (CompanyContext.isPlatformAdmin()) {
                throw new DomainException("Legal hold companyId is required without a company context");
            }
            throw new LegalHoldException(NOT_FOUND_MESSAGE, LegalHoldException.Reason.CROSS_TENANT);
        }
        if (!CompanyContext.isPlatformAdmin() && !requestedCompanyId.equals(contextCompanyId)) {
            throw new LegalHoldException(NOT_FOUND_MESSAGE, LegalHoldException.Reason.CROSS_TENANT);
        }
        return requestedCompanyId;
    }

    private static void validateShape(LegalHoldPlaceCommand command) {
        if ((command.resourceType() == null) != (command.resourceId() == null)) {
            throw new DomainException(
                    "Legal hold resourceType and resourceId must be provided together");
        }
        if (command.resourceType() != null
                && !RESOURCE_TYPE_PATTERN.matcher(command.resourceType()).matches()) {
            throw new DomainException("Legal hold resourceType must match ^[A-Z][A-Z0-9_]{0,63}$");
        }
    }

    private static void validateReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new DomainException("Legal hold reason is required");
        }
    }

    private static void validateExpiry(OffsetDateTime expiresAt, OffsetDateTime now) {
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new LegalHoldException("Legal hold expiresAt must be in the future",
                    LegalHoldException.Reason.EXPIRES_AT_NOT_FUTURE);
        }
    }

    private static UUID requireActor() {
        UUID actorUserId = CompanyContext.getCurrentUserId();
        if (actorUserId == null) {
            throw new DomainException("Legal hold actor is required (no authenticated user in context)");
        }
        return actorUserId;
    }

    private static boolean isTenantWide(LegalHoldPlaceCommand command) {
        return command.resourceType() == null && command.resourceId() == null
                && command.documentTypeId() == null;
    }

    private static boolean isTenantWide(LegalHoldEntity entity) {
        return entity.getResourceType() == null && entity.getResourceId() == null
                && entity.getDocumentTypeId() == null;
    }

    /**
     * Anti-PII details (SPEC section 4): ids and the frozen shape only -- never
     * the reason text, so the caller's motive stays in the hold row.
     */
    private static String details(LegalHoldEntity entity, boolean tenantWide) {
        return "{\"companyId\":\"" + entity.getCompanyId() + "\""
                + ",\"resourceType\":" + jsonStringOrNull(entity.getResourceType())
                + ",\"resourceId\":" + jsonStringOrNull(entity.getResourceId() == null
                        ? null : entity.getResourceId().toString())
                + ",\"documentTypeId\":" + jsonStringOrNull(entity.getDocumentTypeId() == null
                        ? null : entity.getDocumentTypeId().toString())
                + ",\"tenantWide\":" + tenantWide + "}";
    }

    private static String jsonStringOrNull(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private void recordAudit(AuditAction action, LegalHoldEntity entity, String details) {
        String operationKey = action.name().toLowerCase() + ":" + entity.getHoldId();
        auditRecorder.record(new AuditEventDraft(
                action, AUDIT_RESOURCE_TYPE, entity.getHoldId(), AuditOutcome.SUCCESS,
                UUID.randomUUID(), operationKey + ":" + UUID.randomUUID(),
                operationKey, details, entity.getCompanyId()));
    }

    static LegalHoldView toView(LegalHoldEntity entity) {
        return new LegalHoldView(
                entity.getHoldId(),
                entity.getCompanyId(),
                entity.getResourceType(),
                entity.getResourceId(),
                entity.getDocumentTypeId(),
                entity.getReason(),
                entity.getPlacedBy(),
                entity.getPlacedAt(),
                entity.getExpiresAt(),
                entity.getReleasedAt(),
                entity.getReleasedBy());
    }
}
