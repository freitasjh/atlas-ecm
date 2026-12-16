package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * LG-003 tombstone writer (SPEC §6.2, ADR §3.1): single in-place UPDATE of the
 * subject row, six frozen fields, id unchanged, idempotent skip on ERASED, and
 * its own committed REQUIRED transaction (D-F tx separation).
 */
@ExtendWith(MockitoExtension.class)
class UserTombstoneWriterTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private UserRepository userRepository;

    @org.mockito.InjectMocks
    private UserTombstoneWriter writer;

    @Test
    @DisplayName("tombstones all six fields in place, keeping id unchanged")
    void whenTombstone_thenSixFrozenFields() {
        UserEntity user = activeUser();
        doReturn(Optional.of(user)).when(userRepository).findById(USER_ID);

        boolean written = writer.tombstone(USER_ID);

        assertThat(written).isTrue();
        ArgumentCaptor<UserEntity> saved = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).update(saved.capture());
        UserEntity t = saved.getValue();
        assertThat(t.getId()).isEqualTo(USER_ID);
        assertThat(t.getEmail()).isEqualTo("erased+" + USER_ID + "@removed.invalid");
        assertThat(t.getUsername()).isNull();
        assertThat(t.getName()).isEqualTo("[titular removido]");
        assertThat(t.getPasswordHash()).isNull();
        assertThat(t.getGlobalStatus()).isEqualTo(UserStatus.ERASED);
    }

    @Test
    @DisplayName("already ERASED subject: skip with no UPDATE at all")
    void whenAlreadyErased_thenSkipWithoutUpdate() {
        UserEntity user = activeUser();
        user.setGlobalStatus(UserStatus.ERASED);
        doReturn(Optional.of(user)).when(userRepository).findById(USER_ID);

        boolean written = writer.tombstone(USER_ID);

        assertThat(written).isFalse();
        verify(userRepository, never()).update(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("unknown subject: 404, no write")
    void whenUserMissing_thenNotFoundAndNoWrite() {
        doReturn(Optional.empty()).when(userRepository).findById(USER_ID);

        assertThatThrownBy(() -> writer.tombstone(USER_ID))
                .isInstanceOf(UserNotFoundException.class);
        verify(userRepository, never()).update(any());
    }

    @Test
    @DisplayName("tombstone method carries its own REQUIRED transaction")
    void whenMethodInspected_thenRequiredTransaction() throws Exception {
        Transactional tx = UserTombstoneWriter.class.getMethod("tombstone", UUID.class)
                .getAnnotation(Transactional.class);
        assertThat(tx).isNotNull();
        assertThat(tx.propagation()).isEqualTo(Propagation.REQUIRED);
    }

    private static UserEntity activeUser() {
        UserEntity user = new UserEntity();
        user.setId(USER_ID);
        user.setEmail("maria.real@example.com");
        user.setName("Maria Real");
        user.setUsername("mreal");
        user.setPasswordHash("$2a$10$realhash");
        user.setGlobalStatus(UserStatus.ACTIVE);
        return user;
    }
}
