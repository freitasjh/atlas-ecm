package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOutcome;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclEventAction;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditService;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditEventEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclAuditOperationEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditEventRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclAuditOperationRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
public class AclAuditServiceImpl implements AclAuditService {

    private static final Logger log = LoggerFactory.getLogger(AclAuditServiceImpl.class);

    private final AclAuditOperationRepository operationRepository;
    private final AclAuditEventRepository eventRepository;

    public AclAuditServiceImpl(AclAuditOperationRepository operationRepository,
                               AclAuditEventRepository eventRepository) {
        this.operationRepository = Objects.requireNonNull(operationRepository, "operationRepository is required");
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository is required");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AclAuditOperation operation, List<AclAuditEvent> events) {
        recordInternal(operation, events, null);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void recordWithMutation(AclAuditOperation operation,
                                   List<AclAuditEvent> events,
                                   Runnable grantMutation) {
        recordInternal(operation, events, grantMutation);
    }

    private void recordInternal(AclAuditOperation operation,
                                List<AclAuditEvent> events,
                                Runnable grantMutation) {
        validate(operation, events);
        try {
            Optional<AclAuditOperationEntity> existing = operationRepository
                    .findByCompanyIdAndIdempotencyKey(operation.companyId(), operation.idempotencyKey());
            if (existing.isPresent()) {
                handleExisting(existing.get(), operation);
                return;
            }
            if (operation.outcome() == AclAuditOutcome.FAILED) {
                fail("FAILED operation cannot be persisted locally");
                return;
            }

            operationRepository.save(toEntity(operation));
            for (AclAuditEvent event : events) {
                eventRepository.save(toEntity(event));
            }
            if (operation.outcome() == AclAuditOutcome.SUCCESS && grantMutation != null) {
                grantMutation.run();
            }
            operationRepository.flush();
        } catch (AuditConflictException | AuditUnavailableException e) {
            if (e instanceof AuditUnavailableException unavailable) {
                logSecondaryFailure(unavailable, operation);
            }
            throw e;
        } catch (RuntimeException e) {
            AuditUnavailableException unavailable = new AuditUnavailableException(
                    "ACL audit transaction failed", e);
            logSecondaryFailure(unavailable, operation);
            throw unavailable;
        }
    }

    private void handleExisting(AclAuditOperationEntity existing, AclAuditOperation incoming) {
        if (!Objects.equals(existing.getRequestFingerprint(), incoming.requestFingerprint())) {
            throw new AuditConflictException("IDEMPOTENCY_KEY_REUSED");
        }
        if (existing.getOutcome() == AclAuditOutcome.REJECTED
                && incoming.outcome() == AclAuditOutcome.SUCCESS) {
            throw new AuditConflictException("IDEMPOTENCY_KEY_REUSED");
        }
    }

    private void validate(AclAuditOperation operation, List<AclAuditEvent> events) {
        if (operation == null) {
            throw new DomainException("Audit operation is required");
        }
        if (events == null) {
            throw new DomainException("Audit events are required");
        }
        List<AclAuditEvent> immutableEvents = List.copyOf(events);
        for (AclAuditEvent event : immutableEvents) {
            if (event == null || !operation.companyId().equals(event.companyId())
                    || !operation.operationId().equals(event.operationId())) {
                throw new DomainException("Audit event scope must match operation");
            }
            if (operation.outcome() != event.outcome()) {
                throw new DomainException("Audit event outcome must match operation");
            }
            validateAction(operation.action(), event.eventAction());
        }
        if (operation.outcome() == AclAuditOutcome.SUCCESS
                && operation.confirmPublicExposure()
                && immutableEvents.stream().noneMatch(event -> event.eventAction() == AclEventAction.EVERYONE_EXPOSE)) {
            throw new DomainException("Successful public exposure requires an exposure event");
        }
    }

    private void validateAction(AclOperationAction action, AclEventAction eventAction) {
        boolean valid = switch (action) {
            case GRANT_REPLACE -> eventAction == AclEventAction.GRANT_ADDED
                    || eventAction == AclEventAction.GRANT_UPDATED
                    || eventAction == AclEventAction.GRANT_REMOVED
                    || eventAction == AclEventAction.EVERYONE_EXPOSE
                    || eventAction == AclEventAction.EVERYONE_REVOKE
                    || eventAction == AclEventAction.UNKNOWN;
            case GRANT_DELETE -> eventAction == AclEventAction.GRANT_REMOVED
                    || eventAction == AclEventAction.EVERYONE_REVOKE;
            case GRANT_INHERITANCE -> eventAction == AclEventAction.GRANT_UPDATED;
            case REVOCATION, MOVE_RESET -> eventAction == AclEventAction.GRANT_REMOVED;
        };
        if (!valid) {
            throw new DomainException("Audit action does not match operation action");
        }
    }

    private AclAuditOperationEntity toEntity(AclAuditOperation operation) {
        AclAuditOperationEntity entity = new AclAuditOperationEntity();
        entity.setOperationId(operation.operationId());
        entity.setCompanyId(operation.companyId());
        entity.setActorCompanyUserId(operation.actorCompanyUserId());
        entity.setResourceType(operation.resourceType());
        entity.setResourceId(operation.resourceId());
        entity.setAction(operation.action());
        entity.setOutcome(operation.outcome());
        entity.setOccurredAt(toOffsetDateTime(operation.occurredAt()));
        entity.setCorrelationId(operation.correlationId());
        entity.setConfirmPublicExposure(operation.confirmPublicExposure());
        entity.setPayloadHash(operation.payloadHash());
        entity.setErrorCode(operation.errorCode());
        entity.setIdempotencyKey(operation.idempotencyKey());
        entity.setRequestFingerprint(operation.requestFingerprint());
        entity.setRetentionUntil(toOffsetDateTime(operation.retentionUntil()));
        return entity;
    }

    private AclAuditEventEntity toEntity(AclAuditEvent event) {
        AclAuditEventEntity entity = new AclAuditEventEntity();
        entity.setEventId(event.eventId());
        entity.setOperationId(event.operationId());
        entity.setCompanyId(event.companyId());
        entity.setEventAction(event.eventAction());
        entity.setSubjectType(event.subject().type());
        entity.setSubjectId(event.subject().id());
        entity.setPreviousLevel(levelValue(event.previousLevel()));
        entity.setNewLevel(levelValue(event.newLevel()));
        entity.setOutcome(event.outcome());
        entity.setOccurredAt(toOffsetDateTime(event.occurredAt()));
        entity.setSubjectMetadata(subjectMetadata(event.subjectMetadata()));
        entity.setRetentionUntil(toOffsetDateTime(event.retentionUntil()));
        return entity;
    }

    private Integer levelValue(PermissionLevel level) {
        return level == null ? null : level.value();
    }

    private String subjectMetadata(AclAuditEvent.SubjectMetadata metadata) {
        if (metadata == null || metadata.grantId() == null) {
            return "{}";
        }
        return "{\"grant_id\":\"" + metadata.grantId() + "\",\"inherited\":"
                + Boolean.TRUE.equals(metadata.inherited()) + "}";
    }

    private OffsetDateTime toOffsetDateTime(java.time.Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private void fail(String reason) {
        throw new AuditUnavailableException(reason);
    }

    private void logSecondaryFailure(AuditUnavailableException failure, AclAuditOperation operation) {
        try {
            log.error("acl_audit_secondary outcome=FAILED companyId={} operationId={} action={} errorCode={}",
                    operation.companyId(), operation.operationId(), operation.action(), failure.errorCode());
        } catch (RuntimeException ignored) {
        }
    }

    public static class AuditConflictException extends BaseException {
        private static final long serialVersionUID = 1L;

        public AuditConflictException(String message) {
            super(message, HttpStatus.CONFLICT);
        }
    }

    public static class AuditUnavailableException extends BaseException {
        private static final long serialVersionUID = 1L;
        private final String errorCode;

        public AuditUnavailableException(String message) {
            this(message, null);
        }

        public AuditUnavailableException(String message, Throwable cause) {
            super(message, cause, HttpStatus.SERVICE_UNAVAILABLE);
            this.errorCode = "ACL_AUDIT_UNAVAILABLE";
        }

        public String errorCode() {
            return errorCode;
        }
    }
}
