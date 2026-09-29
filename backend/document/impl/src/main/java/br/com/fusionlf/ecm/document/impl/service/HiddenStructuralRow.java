package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * RF-01 / INV-06: the predicate of a structural row that must never reach a projection directed to
 * a client - the physical root ({@code folders.code = 'ROOT'}) and, for documents, a row anchored
 * only on that root.
 *
 * <p><strong>It lives in {@code impl} and is applied as a step of the projection, never in the
 * repository</strong> (ADR-022 §3.1, M-01/M-02/M-03). The repository has two traffics of opposite
 * requirements: a listing is budgeted and must answer with the visible set, while {@code move} and
 * {@code delete} are cascades that need the <em>whole</em> ancestry - including the root segment of
 * the {@code path}. Filtering there truncates the cascade and the total. This class is the single
 * point that both traffics read, applied only on the listing side.</p>
 *
 * <p><strong>Hiding a row is not deleting it</strong> (ADR-022 §6 item 1, INV-07): the readiness
 * check ({@code requireReadableRoot}) keeps running on every read, and {@code findById} on the root
 * keeps answering {@code 200}. The price is one of the 1.000 projection candidates spent on the
 * root (INV-11) - the correct price, because preserving the total order
 * {@code (depth, name, id)} is what makes paging duplicate-free.</p>
 */
final class HiddenStructuralRow {

    private HiddenStructuralRow() {
    }

    /**
     * The physical root is the only structural folder row. {@code code} is the authoritative marker
     * ({@code chk_root_parent} already pins {@code parent_id IS NULL} and {@code depth = 0}); a
     * malformed row that lost its code is <em>not</em> hidden, so the predicate can never swallow a
     * customer folder.
     */
    static boolean isHiddenStructuralRow(FolderEntity folder) {
        return folder != null && folder.getCode() == FolderCode.ROOT;
    }

    /**
     * A document row anchored only on the physical root. Today no write path produces one
     * ({@code RootCannotContainDocumentsException}), so this is the safety net that keeps the
     * listing honest if one ever does.
     */
    static boolean isHiddenStructuralRow(DocumentEntity document, UUID rootId) {
        return document != null && rootId != null && rootId.equals(document.getParentFolderId());
    }

    static List<FolderEntity> withoutHiddenStructuralRows(List<FolderEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows == null ? List.of() : rows;
        }
        List<FolderEntity> kept = new ArrayList<>(rows.size());
        for (FolderEntity row : rows) {
            if (!isHiddenStructuralRow(row)) {
                kept.add(row);
            }
        }
        return kept;
    }

    static List<DocumentEntity> withoutHiddenStructuralRows(List<DocumentEntity> rows, UUID rootId) {
        if (rows == null || rows.isEmpty() || rootId == null) {
            return rows == null ? List.of() : rows;
        }
        List<DocumentEntity> kept = new ArrayList<>(rows.size());
        for (DocumentEntity row : rows) {
            if (!isHiddenStructuralRow(row, rootId)) {
                kept.add(row);
            }
        }
        return kept;
    }
}
