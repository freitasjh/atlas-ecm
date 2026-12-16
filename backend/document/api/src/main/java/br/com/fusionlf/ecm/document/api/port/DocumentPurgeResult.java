package br.com.fusionlf.ecm.document.api.port;

/**
 * Per-batch tallies of a document purge (SPEC §5.5, C-11/ADR-001): the five
 * counters the orchestrator folds into {@code counts} (§5.4). {@code binariesDeleted}
 * counts only real {@code ContentStorage.delete} removals (distinct
 * {@code (company_id, content_hash)} whose blob actually existed).
 */
public record DocumentPurgeResult(long documentsDeleted,
                                  long versionsDeleted,
                                  long locksDeleted,
                                  long contentsDeleted,
                                  long binariesDeleted) {

    public static final DocumentPurgeResult ZERO = new DocumentPurgeResult(0, 0, 0, 0, 0);
}
