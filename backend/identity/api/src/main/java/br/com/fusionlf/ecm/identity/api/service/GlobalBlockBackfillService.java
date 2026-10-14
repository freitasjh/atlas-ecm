package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillReport;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockBackfillResult;

import java.util.UUID;

/**
 * Convergence batch for the global-block cascade (SPEC B).
 *
 * <p>Runtime {@code blockGlobal} suspends every {@code ACTIVE} membership from the day it
 * ships, but rows blocked before it — {@code app_user.status <> ACTIVE} with {@code ACTIVE}
 * memberships still standing — violate the invariant until they are converged. This batch is
 * that convergence, and it is <b>report-first</b>: {@link #dryRun()} writes nothing and
 * returns the debt per company; {@link #applyNextChunk(UUID, int)} may only run after a
 * human has read that report. Each company is committed in its own transaction and the
 * cursor resumes behind the last fully committed company.</p>
 */
public interface GlobalBlockBackfillService {

    GlobalBlockBackfillReport dryRun() throws BaseException;

    GlobalBlockBackfillResult applyNextChunk(UUID afterCompanyId, int limit) throws BaseException;
}
