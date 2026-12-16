package br.com.fusionlf.ecm.accesscontrol.api.service;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Narrow purge port over the ACL audit trail (C-11/ADR-001, SPEC section 5.5:
 * frozen names, package and signatures). Step 3 of the frozen purge order
 * (binaries, documents, acl, audit_event): deletes eligible
 * {@code acl_audit_event} rows first, then eligible
 * {@code acl_audit_operation} rows with zero remaining children
 * ({@code NOT EXISTS} recomputed in the same batch transaction), so an
 * operation whose last event died in this or an earlier batch is collected
 * and an operation with a live child is never touched — the FK RESTRICT is
 * the last defence, never the first.
 *
 * <p>Eligibility mirrors the trail floor of SPEC section 3.3 with SQL inside
 * the impl (the frozen mirror mechanism of section 5.5): {@code
 * retention_until <= now} AND {@code occurred_at + resolved interval <=
 * now}, the interval resolved {@code TENANT>GLOBAL} from {@code
 * retention_policy} with the 7-year floor as default (a policy can only
 * extend, never shorten, the trail), AND no active {@code legal_hold}
 * ({@code ACL_AUDIT_EVENT} on the event, {@code ACL_AUDIT_OPERATION} on the
 * operation, or tenant-wide). No trigger/REVOKE is added to {@code
 * acl_audit_*} (SPEC D9, debt DV-4). Each batch runs in its own {@code
 * REQUIRES_NEW} transaction on the impl bean, so a failed step never undoes
 * committed batches and re-execution converges idempotently.</p>
 *
 * <p>{@code companyId == null} is the global form (every tenant); a non-null
 * value scopes the batch to that tenant.</p>
 */
public interface AclAuditPurgePort {

    /**
     * Deletes one batch of eligible rows, child-first, keyset
     * {@code (retention_until, event_id)}.
     *
     * @param now        eligibility cutoff (the guard re-checks the floor and
     *                   the resolved interval inside the predicate)
     * @param companyId  tenant scope, or {@code null} for a global batch
     * @param batchLimit maximum events selected for this batch (must be &gt; 0)
     * @return deleted row counts, events then operations
     */
    AclAuditPurgeResult purgeExpiredBatch(OffsetDateTime now, UUID companyId, int batchLimit);

    /**
     * Mirror count of the event selection used by {@link #purgeExpiredBatch}
     * (dry-run parity, zero DELETE). Counts eligible events; operations are
     * counted by the batch itself once childless.
     */
    long countExpirable(OffsetDateTime now, UUID companyId);
}
