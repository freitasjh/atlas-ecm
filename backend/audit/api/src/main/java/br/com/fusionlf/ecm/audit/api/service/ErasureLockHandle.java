package br.com.fusionlf.ecm.audit.api.service;

import java.util.Objects;

/**
 * Ownership token of the ADR-001 session advisory lock
 * {@code atlas.retention.purge} (C-11/ADR-002, F1). A successful
 * {@link AuditErasurePort#tryAcquireLock()} returns a fresh handle whose
 * dedicated connection is captured in the release action — never in a shared
 * field — so concurrent confirmations cannot release each other's lock.
 *
 * <p>The handle MUST be used in try-with-resources around the whole window.
 * {@link #close()} releases the advisory lock and closes the dedicated
 * connection (idempotent in practice: closing a dead connection also drops a
 * PostgreSQL session lock).</p>
 */
public record ErasureLockHandle(AutoCloseable releaseAction) implements AutoCloseable {

    public ErasureLockHandle {
        Objects.requireNonNull(releaseAction, "releaseAction must not be null");
    }

    @Override
    public void close() {
        try {
            releaseAction.close();
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException("failed to release erasure advisory lock", failure);
        }
    }
}
