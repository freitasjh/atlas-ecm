package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.document.api.exception.DocumentLockedException;
import br.com.fusionlf.ecm.document.impl.repository.DocumentLockRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Version creation guard. Deliberately depends on the lock repository, not on DocumentLockService:
 * the caller may be the holder and there is no check-in in this path.
 */
@Component
public class DocumentLockGuard {

    private final DocumentLockRepository lockRepository;

    public DocumentLockGuard(DocumentLockRepository lockRepository) {
        this.lockRepository = Objects.requireNonNull(lockRepository, "lockRepository");
    }

    public void assertNotLocked(UUID documentId, UUID companyId) {
        if (documentId == null || companyId == null) {
            return;
        }
        lockRepository.findActiveHolder(documentId, companyId, Instant.now())
                .ifPresent(holder -> {
                    throw new DocumentLockedException(holder);
                });
    }
}
