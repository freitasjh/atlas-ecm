package br.com.fusionlf.ecm.accesscontrol.api.events;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract tests for the {@link NodeGrantsReset} event itself.
 *
 * <p>These assertions used to live in {@code SpringAccessControlEventPublisherTest},
 * where they did not belong: they exercise the event's deterministic
 * {@code idempotencyKey}, not the event-publishing adapter. They moved here when
 * the three duplicated publisher adapters were consolidated into the single
 * {@code commons/impl} bean, so the coverage is preserved without keeping a
 * per-bounded-context publisher test alive.
 */
class NodeGrantsResetTest {

    @Test
    @DisplayName("whenSameIdsDifferentOrder_thenSameIdempotencyKey")
    void whenSameIdsDifferentOrder_thenSameIdempotencyKey() {
        UUID companyId = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        NodeGrantsReset first = new NodeGrantsReset(companyId, ResourceType.FOLDER, List.of(a, b), null,
                NodeGrantsReset.ACTION_MOVE_RESET);
        NodeGrantsReset second = new NodeGrantsReset(companyId, ResourceType.FOLDER, List.of(b, a), null,
                NodeGrantsReset.ACTION_MOVE_RESET);

        assertThat(first.idempotencyKey()).isEqualTo(second.idempotencyKey());
    }

    @Test
    @DisplayName("whenDifferentCompanyOrResourceIds_thenDifferentIdempotencyKey")
    void whenDifferentCompanyOrResourceIds_thenDifferentIdempotencyKey() {
        UUID resourceId = UUID.randomUUID();
        UUID otherResourceId = UUID.randomUUID();

        NodeGrantsReset baseline = new NodeGrantsReset(UUID.randomUUID(), ResourceType.FOLDER,
                List.of(resourceId), null, NodeGrantsReset.ACTION_MOVE_RESET);
        NodeGrantsReset otherResource = new NodeGrantsReset(UUID.randomUUID(), ResourceType.FOLDER,
                List.of(otherResourceId), null, NodeGrantsReset.ACTION_MOVE_RESET);

        assertThat(baseline.idempotencyKey()).isNotEqualTo(otherResource.idempotencyKey());
    }
}
