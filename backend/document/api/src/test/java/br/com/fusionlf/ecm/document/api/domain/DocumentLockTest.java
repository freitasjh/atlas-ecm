package br.com.fusionlf.ecm.document.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentLockTest {

    private final Instant now = Instant.parse("2026-12-16T12:00:00Z");

    @Test
    @DisplayName("the nine-field lock value is immutable and expired is derived, never persisted")
    void whenLockRead_thenNineFieldsAndDerivedExpiry() {
        UUID documentId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        UUID holder = UUID.randomUUID();
        UUID baseVersion = UUID.randomUUID();
        Instant expiresAt = now.plus(1, ChronoUnit.MINUTES);

        DocumentLock lock = new DocumentLock(documentId, companyId, token, holder, baseVersion,
                "editing contract", now.minus(1, ChronoUnit.MINUTES), expiresAt, now);

        assertThat(lock.documentId()).isEqualTo(documentId);
        assertThat(lock.companyId()).isEqualTo(companyId);
        assertThat(lock.lockToken()).isEqualTo(token);
        assertThat(lock.holderCompanyUserId()).isEqualTo(holder);
        assertThat(lock.baseVersionId()).isEqualTo(baseVersion);
        assertThat(lock.comment()).isEqualTo("editing contract");
        assertThat(lock.acquiredAt()).isEqualTo(now.minus(1, ChronoUnit.MINUTES));
        assertThat(lock.expiresAt()).isEqualTo(expiresAt);
        assertThat(lock.isExpired()).isFalse();
        assertThat(DocumentLock.class.getDeclaredFields()).allMatch(field ->
                java.lang.reflect.Modifier.isFinal(field.getModifiers()));
    }

    @Test
    @DisplayName("expired is true when expires_at <= server now")
    void whenExpiredAtBoundary_thenExpiredTrue() {
        DocumentLock lock = new DocumentLock(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), null, now.minus(8, ChronoUnit.HOURS), now, now);

        assertThat(lock.isExpired()).isTrue();
    }
}
