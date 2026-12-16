package br.com.fusionlf.ecm.identity.api.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * LGPD erasure port (C-11/ADR-002, SPEC §6.2). Pure contract: the web layer
 * only translates REST to these two calls; the canonical confirmation hash is
 * frozen here as a static helper so no business rule leaks into the controller.
 *
 * <p>{@code requestErasure} creates the <b>dry RUNNING run</b> (counts + hash
 * frozen in the run row via {@code RetentionRunPort}) and returns the preview.
 * The old "preview never writes" contract is DELETED — the dry run row is the
 * only write, never {@code app_user} or {@code client_ip}.</p>
 *
 * <p>{@code execute} confirms with the second administrator and executes a
 * previously requested run. The subject {@code userId} is recovered from the
 * run row ({@code findRun().counts.subject_user_id}) — deliberately no
 * {@code userId} parameter here.</p>
 */
public interface UserErasureService {

    ErasurePreview requestErasure(UUID userId, UUID requestedBy);

    ErasureResult execute(UUID runId, UUID confirmedBy);

    /**
     * F2: confirm-execute with the hash the second administrator submitted in
     * the request body. It MUST equal the run's stored {@code confirmation_hash};
     * on divergence the run is rejected (HASH_MISMATCH) and a typed 422 is
     * thrown BEFORE any write (tombstone/window/complete/fail). The frozen
     * two-arg {@link #execute(UUID, UUID)} delegates here with {@code null},
     * which means "no submitted hash to compare" for direct service callers.
     */
    ErasureResult execute(UUID runId, UUID confirmedBy, String submittedHash);

    /**
     * Frozen canonical hash (SPEC §6.3): lowercase SHA-256 hex (64 chars) of
     * {@code v1|user=<uuid>|byActor=<n>|byMembership=<n>|ip=<n>|memberships=<n>}.
     * The {@code ip} component is the DISTINCT {@code ip_rows} frozen at preview
     * time — never the remaining rows nor the accumulated progress — so the same
     * string validates both the first confirm and a D-D resume.
     */
    static String confirmationHash(UUID userId, long byActorUserId,
                                   long byActorCompanyUserId, long ipRows,
                                   long membershipsCount) {
        String canonical = "v1|user=" + userId
                + "|byActor=" + byActorUserId
                + "|byMembership=" + byActorCompanyUserId
                + "|ip=" + ipRows
                + "|memberships=" + membershipsCount;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the erasure contract", e);
        }
    }
}
