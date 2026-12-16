package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * The ONLY writer of the LGPD tombstone (C-11/ADR-002, SPEC §6.2/D-F). Its
 * {@code REQUIRED} transaction opens, writes and commits before the erasure
 * orchestrator touches the IP window — so a failure in that window can never
 * roll the tombstone back. In-place UPDATE of the single subject row: no
 * substitute INSERT, no DELETE, no email-original map persisted anywhere.
 */
@Component
public class UserTombstoneWriter {

    private static final String ERASED_NAME = "[titular removido]";

    private final UserRepository userRepository;

    public UserTombstoneWriter(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
    }

    /**
     * @return {@code true} when the row was tombstoned, {@code false} when the
     *         subject was already {@code ERASED} (idempotent resume: no UPDATE).
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean tombstone(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        if (user.getGlobalStatus() == UserStatus.ERASED) {
            return false;
        }
        UUID rowId = user.getId();
        user.setEmail("erased+" + rowId + "@removed.invalid");
        user.setUsername(null);
        user.setName(ERASED_NAME);
        user.setPasswordHash(null);
        user.setGlobalStatus(UserStatus.ERASED);
        userRepository.update(user);
        return true;
    }
}
