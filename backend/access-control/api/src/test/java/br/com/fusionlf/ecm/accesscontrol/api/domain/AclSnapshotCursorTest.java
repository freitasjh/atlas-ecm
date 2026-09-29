package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclSnapshotStore;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AclSnapshotCursorTest {

    private static final String CANONICAL_FILTER = "resourceType=FOLDER|levelAtLeast=READ|includeDraft=false";

    @Test
    void whenFilterHashed_thenDeterministicAndHexEncoded() {
        String first = AclSnapshotCursor.filterHash(CANONICAL_FILTER);
        String second = AclSnapshotCursor.filterHash(CANONICAL_FILTER);

        assertThat(first).isEqualTo(second).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(AclSnapshotCursor.filterHash("resourceType=DOCUMENT|levelAtLeast=READ|includeDraft=false"))
                .isNotEqualTo(first);
    }

    @Test
    void whenFilterHashOfBlankCanonicalForm_thenThrow() {
        assertThatThrownBy(() -> AclSnapshotCursor.filterHash(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.filterHash("  "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenLastKeyDerived_thenDeterministicAndParseable() {
        Instant createdAt = Instant.parse("2026-09-26T10:15:30.123456Z");
        UUID resourceId = UUID.fromString("6f1d2b3c-4a59-4878-9a0b-1c2d3e4f5061");

        String key = AclSnapshotCursor.lastKeyOf(createdAt, resourceId);

        assertThat(key).isEqualTo(AclSnapshotCursor.lastKeyOf(createdAt, resourceId));
        assertThat(AclSnapshotCursor.epochMicrosOf(key))
                .isEqualTo(createdAt.getEpochSecond() * 1_000_000L + 123_456L);
        assertThat(AclSnapshotCursor.resourceIdOf(key)).isEqualTo(resourceId);
    }

    @Test
    void whenLastKeyOfMissingParts_thenThrow() {
        assertThatThrownBy(() -> AclSnapshotCursor.lastKeyOf(null, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.lastKeyOf(Instant.now(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.epochMicrosOf("not-a-key"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenCursorEncoded_thenOpaqueRoundTripKeepsFields() {
        UUID companyId = UUID.randomUUID();
        AclSnapshotCursor cursor = new AclSnapshotCursor(companyId,
                AclSnapshotCursor.filterHash(CANONICAL_FILTER),
                AclSnapshotCursor.lastKeyOf(Instant.parse("2026-09-26T10:15:30Z"), UUID.randomUUID()),
                42L);

        String encoded = cursor.encode();
        AclSnapshotCursor decoded = AclSnapshotCursor.decode(encoded);

        assertThat(encoded).startsWith("v1.").doesNotContain(companyId.toString());
        assertThat(decoded).isEqualTo(cursor);
    }

    @Test
    void whenCursorOfFirstPageEncoded_thenNullLastKeyRoundTrips() {
        AclSnapshotCursor cursor = new AclSnapshotCursor(UUID.randomUUID(),
                AclSnapshotCursor.filterHash(CANONICAL_FILTER), null, 7L);

        assertThat(AclSnapshotCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void whenEncodedCursorTampered_thenFailClosed() {
        AclSnapshotCursor cursor = new AclSnapshotCursor(UUID.randomUUID(),
                AclSnapshotCursor.filterHash(CANONICAL_FILTER), null, 7L);
        String[] parts = cursor.encode().split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (cursor.companyId() + "|" + cursor.filterHash() + "|9|").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> AclSnapshotCursor.decode(forged))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    void whenEncodedCursorMalformed_thenFailClosed() {
        assertThatThrownBy(() -> AclSnapshotCursor.decode(null))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.decode("v2.aaaa.bbbb"))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.decode("v1.only-two-parts"))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    void whenSnapshotChanged_thenFailClosedWithStableCode() {
        AclSnapshotChangedException exception = new AclSnapshotChangedException();

        assertThat(exception.getMessage()).isEqualTo(AclSnapshotChangedException.CODE);
        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(AclSnapshotChangedException.CODE).isEqualTo("ACL_SNAPSHOT_CHANGED");
    }

    @Test
    void whenCursorInvalid_thenThrow() {
        String hash = AclSnapshotCursor.filterHash(CANONICAL_FILTER);
        assertThatThrownBy(() -> new AclSnapshotCursor(null, hash, null, 1L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AclSnapshotCursor(UUID.randomUUID(), "not-a-hash", null, 1L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AclSnapshotCursor(UUID.randomUUID(), hash, null, -1L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenScopeMatches_thenAcceptedAndCrossCompanyFailsClosed() {
        UUID companyId = UUID.randomUUID();
        String hash = AclSnapshotCursor.filterHash(CANONICAL_FILTER);
        AclSnapshotCursor cursor = new AclSnapshotCursor(companyId, hash, null, 3L);

        assertThat(cursor.matchesScope(companyId, hash)).isTrue();
        assertThatCode(() -> cursor.requireScope(companyId, hash)).doesNotThrowAnyException();
        assertThatThrownBy(() -> cursor.requireScope(UUID.randomUUID(), hash))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatThrownBy(() -> cursor.requireScope(companyId, AclSnapshotCursor.filterHash("other")))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    void whenRevisionChanged_thenFailClosed() {
        AclSnapshotCursor cursor = new AclSnapshotCursor(UUID.randomUUID(),
                AclSnapshotCursor.filterHash(CANONICAL_FILTER), null, 3L);

        assertThatCode(() -> AclSnapshotCursor.requireCurrentRevision(3L, 3L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> AclSnapshotCursor.requireCurrentRevision(3L, 4L))
                .isInstanceOf(AclSnapshotChangedException.class);
        assertThatThrownBy(() -> AclSnapshotCursor.requireCurrentRevision(4L, 3L))
                .isInstanceOf(AclSnapshotChangedException.class);
    }

    @Test
    void whenSnapshotAges_thenExpiresExactlyAtFifteenMinutes() {
        Instant createdAt = Instant.parse("2026-09-26T10:00:00Z");

        assertThat(AclSnapshotStore.SNAPSHOT_TTL).isEqualTo(Duration.ofMinutes(15));
        assertThat(AclSnapshotStore.isExpired(createdAt, createdAt.plus(Duration.ofMinutes(14).plusSeconds(59))))
                .isFalse();
        assertThat(AclSnapshotStore.isExpired(createdAt, createdAt.plus(Duration.ofMinutes(15)))).isTrue();
        assertThat(AclSnapshotStore.isExpired(createdAt, createdAt.plus(Duration.ofMinutes(16)))).isTrue();
    }

    @Test
    void whenExpiryEvaluated_thenNullInputsThrow() {
        assertThatThrownBy(() -> AclSnapshotStore.isExpired(null, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AclSnapshotStore.isExpired(Instant.now(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
