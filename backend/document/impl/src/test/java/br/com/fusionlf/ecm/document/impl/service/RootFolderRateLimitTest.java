package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.RateLimitExceededException;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;

/**
 * BE-20 / SEC-07 — the fixed-window creation rate of the collaborative root.
 *
 * <p>{@value RootFolderCreationGuard#MAX_CREATIONS_PER_MINUTE} creations per minute per membership.
 * The window is in-process and per {@code (company, company_user)}; the guard admits up to the cap
 * and refuses the next one with {@code 429 RATE_LIMIT_EXCEEDED}.</p>
 */
@ExtendWith(MockitoExtension.class)
class RootFolderRateLimitTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID ROOT = UUID.randomUUID();
    private static final UUID CREATOR_USER = UUID.randomUUID();
    private static final UUID CREATOR_MEMBERSHIP = UUID.randomUUID();

    @Mock
    private FolderRepository repository;

    @Test
    void whenUpToTheLimit_thenAllowed() {
        stubCounts();
        RootFolderCreationGuard guard = new RootFolderCreationGuard(repository);

        for (int i = 0; i < RootFolderCreationGuard.MAX_CREATIONS_PER_MINUTE; i++) {
            assertThatCode(() -> guard.check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP))
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void whenAboveTheLimit_then429RateLimitExceeded() {
        stubCounts();
        RootFolderCreationGuard guard = new RootFolderCreationGuard(repository);
        for (int i = 0; i < RootFolderCreationGuard.MAX_CREATIONS_PER_MINUTE; i++) {
            guard.check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP);
        }

        assertThatThrownBy(() -> guard.check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(error -> assertThat(error.getMessage()).isEqualTo(RateLimitExceededException.CODE))
                .satisfies(error -> assertThat(((br.com.fusionlf.ecm.commons.api.exceptions.BaseException) error).getHttpStatus().value()).isEqualTo(429));
    }

    @Test
    void whenDifferentMembership_thenItsOwnWindow() {
        stubCounts();
        RootFolderCreationGuard guard = new RootFolderCreationGuard(repository);
        for (int i = 0; i < RootFolderCreationGuard.MAX_CREATIONS_PER_MINUTE; i++) {
            guard.check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP);
        }

        assertThatCode(() -> guard.check(COMPANY, ROOT, CREATOR_USER, UUID.randomUUID()))
                .as("the window is per membership, not per tenant")
                .doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenEvictExpired_withStaleWindow_thenRemoved() throws Exception {
        RootFolderCreationGuard guard = new RootFolderCreationGuard(repository);
        java.lang.reflect.Field windowsField = RootFolderCreationGuard.class.getDeclaredField("windows");
        windowsField.setAccessible(true);
        ConcurrentHashMap<String, Object> windows =
                (ConcurrentHashMap<String, Object>) windowsField.get(guard);
        windows.put("stale", new RootFolderCreationGuard.Window(System.currentTimeMillis() - 120_000L));
        int before = guard.size();

        guard.evictExpired();

        assertThat(guard.size()).isLessThan(before);
        assertThat(windows).doesNotContainKey("stale");
    }

    @Test
    void whenEvictExpired_withFreshWindow_thenKept() {
        stubCounts();
        RootFolderCreationGuard guard = new RootFolderCreationGuard(repository);
        guard.check(COMPANY, ROOT, CREATOR_USER, CREATOR_MEMBERSHIP);

        guard.evictExpired();

        assertThat(guard.size()).isEqualTo(1);
    }

    private void stubCounts() {
        lenient().when(repository.countByCompanyAndParent(COMPANY, ROOT)).thenReturn(0L);
        lenient().when(repository.countByCompanyAndParentAndCreatedBy(COMPANY, ROOT, CREATOR_USER)).thenReturn(0L);
    }
}
