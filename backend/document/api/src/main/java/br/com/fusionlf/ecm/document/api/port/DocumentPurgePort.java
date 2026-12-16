package br.com.fusionlf.ecm.document.api.port;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Destructive purge port over {@code documents} (SPEC §5.5/D-D, C-11/ADR-001):
 * the only physical-delete path for document rows. Frozen contract:
 * <ul>
 *   <li>eligibility: {@code deleted_at IS NOT NULL AND deleted_at + resolved <= now}
 *       with resolution {@code TYPE > TENANT > GLOBAL}, trash default 30d when no
 *       policy applies at all (the §3.1 fail-closed exception, sole exception),
 *       AND no active {@code legal_hold} — all computed in SQL, never in Java;</li>
 *   <li>{@code companyId == null} = global (all tenants); a non-null id never
 *       matches another tenant's rows;</li>
 *   <li>purge never decrements {@code contents.ref_count} (soft-delete already
 *       did, once per distinct hash — DocumentServiceImpl.delete);</li>
 *   <li>binary (always the {@code contents.storage_key}, never the version key)
 *       and the {@code contents} row go only when {@code ref_count == 0} AND no
 *       remaining version references {@code (company_id, content_hash)}.</li>
 * </ul>
 * One call = one batch = one short {@code REQUIRES_NEW} transaction in the impl.
 */
public interface DocumentPurgePort {

    DocumentPurgeResult purgeDeletedBatch(OffsetDateTime now, UUID companyId, int batchLimit);

    long countPurgable(OffsetDateTime now, UUID companyId);

    long countDanglingBlobs(UUID companyId);
}
