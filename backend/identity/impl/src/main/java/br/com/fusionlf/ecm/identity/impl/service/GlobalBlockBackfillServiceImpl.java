package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillReport;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillResult;
import br.com.fusionlf.ecm.identity.api.service.GlobalBlockBackfillService;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class GlobalBlockBackfillServiceImpl implements GlobalBlockBackfillService {

    private static final Logger log = LoggerFactory.getLogger(GlobalBlockBackfillServiceImpl.class);
    private static final int MAX_CHUNK = 100;

    private final CompanyUserRepository companyUserRepository;
    private final GlobalBlockBackfillChunk chunk;

    public GlobalBlockBackfillServiceImpl(CompanyUserRepository companyUserRepository,
                                          GlobalBlockBackfillChunk chunk) {
        this.companyUserRepository = companyUserRepository;
        this.chunk = chunk;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public GlobalBlockBackfillReport dryRun() throws BaseException {
        try {
            List<Object[]> rows = companyUserRepository.countDebtByCompany();
            List<GlobalBlockBackfillReport.CompanyDebt> debts = new ArrayList<>();
            int total = 0;
            for (Object[] row : rows) {
                UUID companyId = (UUID) row[0];
                int memberships = ((Number) row[1]).intValue();
                debts.add(new GlobalBlockBackfillReport.CompanyDebt(companyId, memberships));
                total += memberships;
            }
            log.info("Global-block backfill dry-run: {} companies, {} memberships", debts.size(), total);
            return new GlobalBlockBackfillReport(debts.size(), total, List.copyOf(debts));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to compute backfill report: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public GlobalBlockBackfillResult applyNextChunk(UUID afterCompanyId, int limit) throws BaseException {
        try {
            if (limit < 1 || limit > MAX_CHUNK) {
                throw new DomainException("limit must be 1..100");
            }
            List<UUID> companies = companyUserRepository.findDebtCompanyIds(afterCompanyId, limit);
            int suspended = 0;
            UUID cursor = afterCompanyId;
            for (UUID companyId : companies) {
                suspended += chunk.applyCompany(companyId);
                cursor = companyId;
            }
            // Termination is exact, not "the page came back short": a full page can still be the
            // last one (limit 1 converges one company per call), so `done` probes for any debt
            // behind the cursor instead of guessing from the page size.
            boolean done = companyUserRepository.findDebtCompanyIds(cursor, 1).isEmpty();
            log.warn("Global-block backfill chunk: {} companies, {} suspended, done={}",
                    companies.size(), suspended, done);
            return new GlobalBlockBackfillResult(companies.size(), suspended, cursor, done);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to apply backfill chunk: " + e.getMessage(), e);
        }
    }
}
