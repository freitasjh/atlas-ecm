package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * One atomic unit of the global-block convergence batch: a single company.
 *
 * <p>{@code REQUIRES_NEW} is the atomicity: the company commits or rolls back as a whole,
 * independently of the orchestrator and of every other company. A failure throws out of
 * {@link #applyCompany} without a partial result, so the orchestrator's cursor still points
 * at the last fully committed company and the run resumes by replaying from there. The
 * backfill never invents an actor (there is no human behind a convergence), so the audit
 * rows it appends carry a null {@code actedBy} with origin {@code BACKFILL}.</p>
 */
@Service
public class GlobalBlockBackfillChunk {

    private final CompanyUserRepository companyUserRepository;
    private final GlobalBlockCascader cascader;

    public GlobalBlockBackfillChunk(CompanyUserRepository companyUserRepository,
                                    GlobalBlockCascader cascader) {
        this.companyUserRepository = companyUserRepository;
        this.cascader = cascader;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int applyCompany(UUID companyId) throws BaseException {
        try {
            if (companyId == null) {
                throw new DomainException("companyId is required");
            }
            List<CompanyUserEntity> debt =
                    companyUserRepository.findActiveOfBlockedUsersInCompany(companyId);
            int suspended = 0;
            for (CompanyUserEntity membership : debt) {
                if (cascader.cascade(membership, GlobalBlockOrigin.BACKFILL, null)) {
                    suspended++;
                }
            }
            return suspended;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to backfill company: " + e.getMessage(), e);
        }
    }
}
