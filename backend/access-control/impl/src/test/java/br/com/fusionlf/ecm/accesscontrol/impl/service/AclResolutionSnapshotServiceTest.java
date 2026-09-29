package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclSnapshotCursor;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSnapshotChangedException;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclSnapshotStore;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.AclResolutionSnapshotEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclGrantRevisionRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclResolutionSnapshotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit coverage of the B7.2 snapshot store with both repositories mocked: TTL edge, deterministic
 * hash and page key, fail-closed scope, snapshot lifecycle and idempotent purge. The monotonic
 * counter itself is a PostgreSQL {@code revision = revision + 1}, so it is proven against a real
 * database in {@code AclSnapshotConsistencyIT} rather than mocked here.
 */
@ExtendWith(MockitoExtension.class)
class AclResolutionSnapshotServiceTest {

    private static final UUID COMPANY = UUID.fromString("f1000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_COMPANY = UUID.fromString("f1000000-0000-4000-8000-000000000002");
    private static final String CANONICAL_FILTER = "resourceType=DOCUMENT|levelAtLeast=READ|includeDraft=false";
    private static final Instant NOW = Instant.parse("2026-09-26T12:00:00Z");

    @Mock
    private AclResolutionSnapshotRepository snapshotRepository;
    @Mock
    private AclGrantRevisionRepository revisionRepository;

    private AclResolutionSnapshotService service;

    @BeforeEach
    void setUp() {
        service = new AclResolutionSnapshotService(snapshotRepository, revisionRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Nested
    @DisplayName("TTL")
    class Ttl {

        @Test
        @DisplayName("whenTtlIs15Minutes_thenFourteenFiftyNineIsLiveAndFifteenHoursIsNot")
        void whenTtlIs15Minutes_thenFourteenFiftyNineIsLiveAndFifteenHoursIsNot() {
            assertThat(AclSnapshotStore.SNAPSHOT_TTL).isEqualTo(java.time.Duration.ofMinutes(15));

            Instant created = NOW;
            assertThat(AclSnapshotStore.isExpired(created, created.plusSeconds(14 * 60 + 59))).isFalse();
            assertThat(AclSnapshotStore.isExpired(created, created.plusSeconds(15 * 60))).isTrue();

            assertThat(AclResolutionSnapshotService.isExpiredAt(offset(created).plusSeconds(14 * 60 + 59),
                    offset(created))).isFalse();
            assertThat(AclResolutionSnapshotService.isExpiredAt(offset(created), offset(created))).isTrue();
        }

        @Test
        @DisplayName("whenResumeFindsExpiredRow_thenFailsClosed")
        void whenResumeFindsExpiredRow_thenFailsClosed() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(session(3L, offset(NOW).minusSeconds(1))));

            assertThatThrownBy(() -> service.resume(cursor)).isInstanceOf(AclSnapshotChangedException.class);
            verify(revisionRepository, never()).advance(any());
            verify(revisionRepository, never()).current(any());
        }
    }

    @Nested
    @DisplayName("Deterministic hash and page key")
    class DeterministicHashAndPageKey {

        @Test
        @DisplayName("whenSameFilterHashedTwice_thenHashIsStableAndPiiFree")
        void whenSameFilterHashedTwice_thenHashIsStableAndPiiFree() {
            when(revisionRepository.current(COMPANY)).thenReturn(1L);
            when(snapshotRepository.savedAndFlush(any(AclResolutionSnapshotEntity.class)))
                    .thenAnswer(call -> call.getArgument(0));

            AclSnapshotCursor first = service.open(COMPANY, CANONICAL_FILTER);
            AclSnapshotCursor second = service.open(COMPANY, CANONICAL_FILTER);

            assertThat(first.filterHash()).isEqualTo(second.filterHash()).hasSize(64)
                    .doesNotContain("example.invalid", "@", "DOCUMENT");
        }

        @Test
        @DisplayName("whenLastKeyRendered_thenSameBoundaryProducesSameKey")
        void whenLastKeyRendered_thenSameBoundaryProducesSameKey() {
            UUID resourceId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-09-26T10:15:30.123456Z");

            String first = AclSnapshotCursor.lastKeyOf(createdAt, resourceId);
            String second = AclSnapshotCursor.lastKeyOf(createdAt, resourceId);

            assertThat(first).isEqualTo(second);
            assertThat(AclSnapshotCursor.resourceIdOf(first)).isEqualTo(resourceId);
            assertThat(AclSnapshotCursor.epochMicrosOf(first))
                    .isEqualTo(createdAt.getEpochSecond() * 1_000_000L + createdAt.getNano() / 1_000L);
        }
    }

    @Nested
    @DisplayName("Fail-closed scope")
    class FailClosedScope {

        @Test
        @DisplayName("whenRowBelongsToAnotherCompany_thenResumeFailsClosed")
        void whenRowBelongsToAnotherCompany_thenResumeFailsClosed() {
            AclSnapshotCursor neighbour = new AclSnapshotCursor(OTHER_COMPANY,
                    AclSnapshotCursor.filterHash(CANONICAL_FILTER), "1000000-" + UUID.randomUUID(), 3L);
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), anyLong(), any()))
                    .thenReturn(Optional.empty());
            CompanyContext.set(COMPANY, UUID.randomUUID(), UUID.randomUUID(), List.of("COMPANY_ADMIN"));

            try {
                // The tenant guard rejects before any lookup, so a neighbour's snapshot row — live
                // revision or not — can never be read from this tenant.
                assertThatThrownBy(() -> service.resume(neighbour))
                        .isInstanceOf(AclSnapshotChangedException.class);
                assertThatThrownBy(() -> service.resume(cursor(3L, "1000000-" + UUID.randomUUID())))
                        .isInstanceOf(AclSnapshotChangedException.class);
            } finally {
                CompanyContext.clear();
            }
            verify(snapshotRepository, never()).findSnapshot(eq(OTHER_COMPANY), anyString(), anyLong(), any());
        }

        @Test
        @DisplayName("whenCursorIsMissing_thenResumeFailsClosed")
        void whenCursorIsMissing_thenResumeFailsClosed() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.resume(cursor)).isInstanceOf(AclSnapshotChangedException.class);
            verify(revisionRepository, never()).current(any());
        }

        @Test
        @DisplayName("whenClaimedRevisionDiffersFromLiveCounter_thenResumeFailsClosed")
        void whenClaimedRevisionDiffersFromLiveCounter_thenResumeFailsClosed() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(session(3L, offset(NOW).plusSeconds(600))));
            when(revisionRepository.current(COMPANY)).thenReturn(4L);

            assertThatThrownBy(() -> service.resume(cursor)).isInstanceOf(AclSnapshotChangedException.class);
        }

        @Test
        @DisplayName("whenRowRevisionDiffersFromCursor_thenResumeFailsClosed")
        void whenRowRevisionDiffersFromCursor_thenResumeFailsClosed() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            AclResolutionSnapshotEntity row = session(9L, offset(NOW).plusSeconds(600));
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(row));

            assertThatThrownBy(() -> service.resume(cursor)).isInstanceOf(AclSnapshotChangedException.class);
        }

        @Test
        @DisplayName("whenCursorIsNullOrTampered_thenFailsClosed")
        void whenCursorIsNullOrTampered_thenFailsClosed() {
            assertThatThrownBy(() -> service.resume(null)).isInstanceOf(AclSnapshotChangedException.class);

            String encoded = cursor(3L, "1000000-" + UUID.randomUUID()).encode();
            String tampered = encoded.substring(0, encoded.length() - 4) + "AAAA";
            assertThatThrownBy(() -> AclSnapshotCursor.decode(tampered))
                    .isInstanceOf(AclSnapshotChangedException.class);
        }
    }

    @Nested
    @DisplayName("Snapshot lifecycle")
    class SnapshotLifecycle {

        @Test
        @DisplayName("whenOpened_thenRowCarriesTenantFilterHashAndLiveRevision")
        void whenOpened_thenRowCarriesTenantFilterHashAndLiveRevision() {
            when(revisionRepository.current(COMPANY)).thenReturn(7L);
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(7L), isNull()))
                    .thenReturn(Optional.empty());
            when(snapshotRepository.savedAndFlush(any(AclResolutionSnapshotEntity.class)))
                    .thenAnswer(call -> call.getArgument(0));

            AclSnapshotCursor opened = service.open(COMPANY, CANONICAL_FILTER);

            ArgumentCaptor<AclResolutionSnapshotEntity> captor = ArgumentCaptor.forClass(
                    AclResolutionSnapshotEntity.class);
            verify(snapshotRepository).savedAndFlush(captor.capture());
            AclResolutionSnapshotEntity row = captor.getValue();
            assertThat(row.getCompanyId()).isEqualTo(COMPANY);
            assertThat(row.getGrantRevision()).isEqualTo(7L);
            assertThat(row.getLastSortKey()).isNull();
            assertThat(row.getExpiresAt()).isEqualTo(offset(NOW).plus(AclSnapshotStore.SNAPSHOT_TTL));
            assertThat(opened.grantRevision()).isEqualTo(7L);
            assertThat(opened.lastKey()).isNull();
        }

        @Test
        @DisplayName("whenOpenedAgainAtSameRevision_thenReusesTheLiveRow")
        void whenOpenedAgainAtSameRevision_thenReusesTheLiveRow() {
            AclSnapshotCursor opened = openCursor(7L);
            when(revisionRepository.current(COMPANY)).thenReturn(7L);
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(7L), isNull()))
                    .thenReturn(Optional.of(session(7L, offset(NOW).plusSeconds(600))));

            AclSnapshotCursor reopened = service.open(COMPANY, CANONICAL_FILTER);

            assertThat(reopened).isEqualTo(opened);
            verify(snapshotRepository, never()).savedAndFlush(any(AclResolutionSnapshotEntity.class));
        }

        @Test
        @DisplayName("whenRefreshed_thenLifetimeExtendsWithoutTouchingRevisionOrBoundary")
        void whenRefreshed_thenLifetimeExtendsWithoutTouchingRevisionOrBoundary() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            AclResolutionSnapshotEntity session = session(3L, offset(NOW).plusSeconds(600));
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(session));
            when(revisionRepository.current(COMPANY)).thenReturn(3L);
            when(snapshotRepository.refreshLifetime(any(UUID.class), any(), any())).thenReturn(1);

            service.refresh(cursor);

            verify(snapshotRepository).refreshLifetime(session.getSnapshotId(), offset(NOW),
                    offset(NOW).plus(AclSnapshotStore.SNAPSHOT_TTL));
            assertThat(session.getGrantRevision()).isEqualTo(3L);
        }

        @Test
        @DisplayName("whenBoundaryIsNew_thenItIsMaterializedOnceInsideTheVerifiedSession")
        void whenBoundaryIsNew_thenItIsMaterializedOnceInsideTheVerifiedSession() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(session(3L, offset(NOW).plusSeconds(600))));
            when(revisionRepository.current(COMPANY)).thenReturn(3L);
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), eq(cursor.lastKey())))
                    .thenReturn(Optional.empty());

            assertThat(service.resume(cursor)).isEqualTo(cursor);

            ArgumentCaptor<AclResolutionSnapshotEntity> captor = ArgumentCaptor.forClass(
                    AclResolutionSnapshotEntity.class);
            verify(snapshotRepository).savedAndFlush(captor.capture());
            assertThat(captor.getValue().getLastSortKey()).isEqualTo(cursor.lastKey());
            assertThat(captor.getValue().getGrantRevision()).isEqualTo(3L);
        }

        @Test
        @DisplayName("whenBoundaryAlreadyExists_thenNoSecondRowIsWritten")
        void whenBoundaryAlreadyExists_thenNoSecondRowIsWritten() {
            AclSnapshotCursor cursor = cursor(3L, "1000000-" + UUID.randomUUID());
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), isNull()))
                    .thenReturn(Optional.of(session(3L, offset(NOW).plusSeconds(600))));
            when(revisionRepository.current(COMPANY)).thenReturn(3L);
            when(snapshotRepository.findSnapshot(eq(COMPANY), anyString(), eq(3L), eq(cursor.lastKey())))
                    .thenReturn(Optional.of(boundary(3L, cursor.lastKey())));

            assertThat(service.resume(cursor)).isEqualTo(cursor);
            verify(snapshotRepository, never()).savedAndFlush(any(AclResolutionSnapshotEntity.class));
        }

        @Test
        @DisplayName("whenPurged_thenOnlyExpiredRowsGoAndReplayDeletesNothing")
        void whenPurged_thenOnlyExpiredRowsGoAndReplayDeletesNothing() {
            when(snapshotRepository.deleteExpired(offset(NOW))).thenReturn(4, 0);

            assertThat(service.purgeExpired()).isEqualTo(4);
            assertThat(service.purgeExpired()).isZero();
            verify(snapshotRepository, org.mockito.Mockito.times(2)).deleteExpired(offset(NOW));
        }
    }

    @Test
    @DisplayName("whenCurrentRevisionRead_thenCounterIsTheOnlySourceAndNoWriteHappens")
    void whenCurrentRevisionRead_thenCounterIsTheOnlySourceAndNoWriteHappens() {
        when(revisionRepository.current(COMPANY)).thenReturn(12L);

        assertThat(service.currentRevision(COMPANY)).isEqualTo(12L);
        verifyNoInteractions(snapshotRepository);
    }

    @Test
    @DisplayName("whenRevisionAdvanced_thenDelegateOwnsTheAtomicIncrement")
    void whenRevisionAdvanced_thenDelegateOwnsTheAtomicIncrement() {
        when(revisionRepository.advance(COMPANY)).thenReturn(1L);

        new PersistentGrantRevisionAdvancer(revisionRepository).advance(COMPANY);

        verify(revisionRepository).advance(COMPANY);
        verify(revisionRepository, never()).current(any());
    }

    @Test
    @DisplayName("whenRevisionIsQueriedForUnknownTenant_thenZeroWithoutWriting")
    void whenRevisionIsQueriedForUnknownTenant_thenZeroWithoutWriting() {
        when(revisionRepository.current(any(UUID.class))).thenReturn(0L);

        assertThat(service.currentRevision(COMPANY)).isZero();
        verify(revisionRepository, never()).advance(any());
    }

    @Test
    @DisplayName("whenNoLiveRowMatches_thenRepositoryIsQueriedByTheFullLogicalKey")
    void whenNoLiveRowMatches_thenRepositoryIsQueriedByTheFullLogicalKey() {
        AclSnapshotCursor cursor = cursor(5L, "2000000-" + UUID.randomUUID());
        when(snapshotRepository.findSnapshot(any(UUID.class), anyString(), anyLong(), any()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resume(cursor)).isInstanceOf(AclSnapshotChangedException.class);
        verify(snapshotRepository).findSnapshot(COMPANY, cursor.filterHash(), 5L, null);
    }

    private static AclSnapshotCursor cursor(long revision, String lastKey) {
        return new AclSnapshotCursor(COMPANY, AclSnapshotCursor.filterHash(CANONICAL_FILTER), lastKey, revision);
    }

    @SuppressWarnings("null")
    private static AclSnapshotCursor openCursor(long revision) {
        return new AclSnapshotCursor(COMPANY, AclSnapshotCursor.filterHash(CANONICAL_FILTER), null, revision);
    }

    private static AclResolutionSnapshotEntity session(long revision, OffsetDateTime expiresAt) {
        AclResolutionSnapshotEntity entity = row(COMPANY, AclSnapshotCursor.filterHash(CANONICAL_FILTER), revision,
                null, expiresAt);
        return entity;
    }

    private static AclResolutionSnapshotEntity boundary(long revision, String lastSortKey) {
        return row(COMPANY, AclSnapshotCursor.filterHash(CANONICAL_FILTER), revision, lastSortKey,
                offset(NOW).plusSeconds(600));
    }

    private static AclResolutionSnapshotEntity row(UUID companyId, String filterHash, long revision,
                                                   String lastSortKey, OffsetDateTime expiresAt) {
        AclResolutionSnapshotEntity entity = new AclResolutionSnapshotEntity();
        entity.setSnapshotId(UUID.randomUUID());
        entity.setCompanyId(companyId);
        entity.setFilterHash(filterHash);
        entity.setGrantRevision(revision);
        entity.setLastSortKey(lastSortKey);
        entity.setCreatedAt(offset(NOW));
        entity.setRefreshedAt(offset(NOW));
        entity.setExpiresAt(expiresAt);
        return entity;
    }

    private static OffsetDateTime offset(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
