package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Opaque, tenant-scoped pagination cursor of the logical grant snapshot (SPEC §2.4). It carries
 * exactly what a resume needs and nothing else: the {@code companyId} the snapshot belongs to, the
 * deterministic hash of the canonical filter, the deterministic last key of the page boundary and
 * the {@code grantRevision} observed when the snapshot was opened.
 *
 * <p><b>The revision carried here is a claim, never an authority.</b> A client can echo, replay or
 * forge the envelope; the store re-reads the authoritative tenant revision and the persisted
 * snapshot row before serving a page, so a hand-crafted {@code grantRevision} grants nothing. Scope
 * checks likewise compare against the authenticated company, never against the cursor alone.</p>
 *
 * <p>The wire form is {@code v1.<base64url(payload)>.<base64url(sha-256(payload))>}. The digest
 * detects corruption and truncated or hand-edited envelopes, which fail closed as
 * {@link AclSnapshotChangedException}; it is not a signature and no secret is involved, because the
 * store — not the envelope — is the authority.</p>
 *
 * <p>Page ordering is {@code createdAt DESC, id ASC} (ADR-020 §1). {@link #lastKeyOf} renders the
 * boundary in a form the keyset predicate can consume deterministically, so no consumer has to
 * re-implement the encoding.</p>
 */
public record AclSnapshotCursor(UUID companyId, String filterHash, String lastKey, long grantRevision) {

    public static final String ENVELOPE_PREFIX = "v1";
    private static final String ENVELOPE_SEPARATOR = ".";
    private static final String FIELD_SEPARATOR = "|";
    private static final String FILTER_HASH_PATTERN = "[0-9a-f]{64}";
    private static final String LAST_KEY_SEPARATOR = "-";

    public AclSnapshotCursor {
        if (companyId == null) {
            throw new IllegalArgumentException("companyId must not be null");
        }
        if (filterHash == null || !filterHash.matches(FILTER_HASH_PATTERN)) {
            throw new IllegalArgumentException("filterHash must be a lowercase hex SHA-256 digest");
        }
        if (grantRevision < 0) {
            throw new IllegalArgumentException("grantRevision must not be negative");
        }
    }

    /**
     * Deterministic digest of a canonical, already normalized and PII-free filter description. The
     * same logical request always hashes the same way, so a replay produces the same snapshot key.
     */
    public static String filterHash(String canonicalFilter) {
        if (canonicalFilter == null || canonicalFilter.isBlank()) {
            throw new IllegalArgumentException("canonicalFilter must not be blank");
        }
        return sha256Hex(canonicalFilter);
    }

    /**
     * Deterministic page boundary for the {@code createdAt DESC, id ASC} order. Instant precision
     * beyond microseconds is dropped on purpose: PostgreSQL {@code timestamptz} keeps microseconds,
     * so a finer client clock must not produce a key the database cannot match.
     */
    public static String lastKeyOf(Instant createdAt, UUID resourceId) {
        if (createdAt == null || resourceId == null) {
            throw new IllegalArgumentException("createdAt and resourceId are required");
        }
        return epochMicros(createdAt) + LAST_KEY_SEPARATOR + resourceId;
    }

    public static long epochMicrosOf(String lastKey) {
        return parseLastKey(lastKey).epochMicros();
    }

    public static UUID resourceIdOf(String lastKey) {
        return parseLastKey(lastKey).resourceId();
    }

    /** True only when the cursor belongs to the given tenant and filter; never a client decision. */
    public boolean matchesScope(UUID authenticatedCompanyId, String expectedFilterHash) {
        return companyId.equals(authenticatedCompanyId) && filterHash.equals(expectedFilterHash);
    }

    /** Fail-closed scope guard: cross-company or cross-filter cursor answers the generic 503. */
    public void requireScope(UUID authenticatedCompanyId, String expectedFilterHash) {
        if (!matchesScope(authenticatedCompanyId, expectedFilterHash)) {
            throw new AclSnapshotChangedException();
        }
    }

    /**
     * Fail-closed revision guard. The authoritative revision always comes from the store; a
     * mismatch in either direction means the logical grant state moved since the snapshot opened.
     */
    public static void requireCurrentRevision(long claimedRevision, long currentRevision) {
        if (claimedRevision != currentRevision) {
            throw new AclSnapshotChangedException();
        }
    }

    /** Serializes to the opaque wire form. Never logs or stores subject, PII or token material. */
    public String encode() {
        String payload = companyId + FIELD_SEPARATOR + filterHash + FIELD_SEPARATOR + grantRevision
                + FIELD_SEPARATOR + (lastKey == null ? "" : lastKey);
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return ENVELOPE_PREFIX + ENVELOPE_SEPARATOR + encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + ENVELOPE_SEPARATOR + encoder.encodeToString(sha256(payload));
    }

    /**
     * Parses the opaque wire form. Any structural, version, digest or field violation fails closed
     * as {@link AclSnapshotChangedException} instead of surfacing a parse detail to the caller.
     */
    public static AclSnapshotCursor decode(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            throw new AclSnapshotChangedException();
        }
        String[] parts = encoded.split("\\" + ENVELOPE_SEPARATOR, -1);
        if (parts.length != 3 || !ENVELOPE_PREFIX.equals(parts[0])) {
            throw new AclSnapshotChangedException();
        }
        Base64.Decoder decoder = Base64.getUrlDecoder();
        final String payload;
        final byte[] expectedDigest;
        try {
            payload = new String(decoder.decode(parts[1]), StandardCharsets.UTF_8);
            expectedDigest = decoder.decode(parts[2]);
        } catch (IllegalArgumentException e) {
            throw new AclSnapshotChangedException();
        }
        if (!MessageDigest.isEqual(expectedDigest, sha256(payload))) {
            throw new AclSnapshotChangedException();
        }
        String[] fields = payload.split("\\" + FIELD_SEPARATOR, -1);
        if (fields.length != 4) {
            throw new AclSnapshotChangedException();
        }
        try {
            long revision = Long.parseLong(fields[2]);
            String lastKey = fields[3].isEmpty() ? null : fields[3];
            if (lastKey != null) {
                parseLastKey(lastKey);
            }
            return new AclSnapshotCursor(UUID.fromString(fields[0]), fields[1], lastKey, revision);
        } catch (IllegalArgumentException e) {
            throw new AclSnapshotChangedException();
        }
    }

    private static PageKey parseLastKey(String lastKey) {
        if (lastKey == null || lastKey.isBlank()) {
            throw new IllegalArgumentException("lastKey must not be blank");
        }
        int separator = lastKey.indexOf(LAST_KEY_SEPARATOR);
        if (separator <= 0 || separator == lastKey.length() - 1) {
            throw new IllegalArgumentException("lastKey is not a valid page boundary");
        }
        try {
            return new PageKey(Long.parseLong(lastKey.substring(0, separator)),
                    UUID.fromString(lastKey.substring(separator + 1)));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("lastKey is not a valid page boundary", e);
        }
    }

    private record PageKey(long epochMicros, UUID resourceId) {
    }

    private static long epochMicros(Instant instant) {
        return instant.getEpochSecond() * 1_000_000L + instant.getNano() / 1_000L;
    }

    private static String sha256Hex(String value) {
        return HexFormat.of().formatHex(sha256(value));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the platform", e);
        }
    }
}
