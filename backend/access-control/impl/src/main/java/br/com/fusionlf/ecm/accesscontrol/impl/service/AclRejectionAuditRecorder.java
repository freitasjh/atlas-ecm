package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditEvent;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclAuditOperation;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclAuditService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Commits a {@code REJECTED} operation in its own transaction (ADR-018 §3.2). The application
 * service runs inside a transaction that is rolled back by the {@code 422} it throws, so the
 * rejection audit needs an independent commit: audit-only, zero grant, zero revision. The same
 * independent commit serves the anti-oracle denial of a foreign subject ({@code 404}), which is
 * also a security event that must leave a trace (OWASP A09) and also rolls its transaction back.
 */
@Component
public class AclRejectionAuditRecorder {

    private final AclAuditService auditService;

    public AclRejectionAuditRecorder(AclAuditService auditService) {
        this.auditService = Objects.requireNonNull(auditService, "auditService must not be null");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AclAuditOperation operation, List<AclAuditEvent> events) {
        auditService.record(operation, events);
    }
}
