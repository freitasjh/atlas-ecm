package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import br.com.fusionlf.ecm.identity.api.events.IdentityGlobalBlock;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.IdentityGlobalBlockAuditEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.IdentityGlobalBlockAuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * The single writer of the global-block cascade rows (SPEC B).
 *
 * <p>Both producers — the live {@code UserServiceImpl.blockGlobal} and the historical
 * {@code GlobalBlockBackfillChunk} — funnel through {@link #cascade}: the choke point
 * ({@link CompanyUserSuspension}) decides the transition, and only an effective transition
 * persists the membership, appends the durable {@code IDENTITY_GLOBAL_BLOCK} audit row
 * (origin + tenant) and publishes the event. A skipped row writes nothing at all: no remark,
 * no audit, no event. Joins the caller's transaction, so the caller's atomicity is what
 * makes the chunk atomic.</p>
 */
@Service
public class GlobalBlockCascader {

    private static final Logger log = LoggerFactory.getLogger(GlobalBlockCascader.class);

    private final CompanyUserRepository companyUserRepository;
    private final IdentityGlobalBlockAuditRepository auditRepository;
    private final ApplicationEventPublisher publisher;

    public GlobalBlockCascader(CompanyUserRepository companyUserRepository,
                               IdentityGlobalBlockAuditRepository auditRepository,
                               ApplicationEventPublisher publisher) {
        this.companyUserRepository = companyUserRepository;
        this.auditRepository = auditRepository;
        this.publisher = publisher;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean cascade(CompanyUserEntity membership, GlobalBlockOrigin origin, UUID by) {
        if (membership == null || origin == null) {
            return false;
        }
        if (!CompanyUserSuspension.applyGlobalBlock(membership)) {
            return false;
        }
        companyUserRepository.update(membership);

        IdentityGlobalBlockAuditEntity audit = new IdentityGlobalBlockAuditEntity();
        audit.setUserId(membership.getUserId());
        audit.setCompanyId(membership.getCompanyId());
        audit.setAction(IdentityGlobalBlockAuditEntity.ACTION);
        audit.setOrigin(origin);
        audit.setActedBy(by);
        audit.setOccurredAt(Instant.now());
        audit.setCreatedAt(LocalDateTime.now());
        audit.setUpdatedAt(LocalDateTime.now());
        auditRepository.save(audit);

        publisher.publishEvent(new IdentityGlobalBlock(membership.getUserId(), membership.getCompanyId(),
                membership.getId(), origin, by));
        log.warn("Membership suspended by global block userId={} companyId={} origin={}",
                membership.getUserId(), membership.getCompanyId(), origin);
        return true;
    }
}
