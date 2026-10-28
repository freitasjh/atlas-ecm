package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the fail-closed contract of {@link NodeInheritanceReader#inheritPermissionsIncludingDeleted}
 * (ADENDO-03 §3.1(2)).
 *
 * <p>A Mockito mock of the interface returns {@code false} for a {@code default} method, so a test
 * that spies the port would pass vacuously. Every case here uses a real (anonymous) implementation
 * so the actual default body runs.</p>
 */
class NodeInheritanceReaderDefaultTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID NODE = UUID.randomUUID();

    @Test
    @DisplayName("BE-17: default not overridden -> UnsupportedOperationException, never a silent false")
    void whenDefaultNotOverridden_thenThrowsUnsupportedOperation() {
        NodeInheritanceReader reader = readerCounting(new AtomicInteger());

        assertThatThrownBy(() -> reader.inheritPermissionsIncludingDeleted(COMPANY,
                ResourceType.DOCUMENT, NODE))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("BE-17: default never delegates to the filtered read (delegating would reintroduce deleted_at)")
    void whenDefaultNotOverridden_thenNeverDelegates() {
        AtomicInteger filteredReads = new AtomicInteger();
        NodeInheritanceReader reader = readerCounting(filteredReads);

        assertThatThrownBy(() -> reader.inheritPermissionsIncludingDeleted(COMPANY,
                ResourceType.DOCUMENT, NODE))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(filteredReads).hasValue(0);
    }

    @Test
    @DisplayName("BE-17: an implementation that overrides the default keeps its own value")
    void whenImplementationOverrides_thenUsesItsOwnValue() {
        NodeInheritanceReader reader = new NodeInheritanceReader() {
            @Override
            public boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId) {
                return true;
            }

            @Override
            public List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId) {
                return List.of();
            }

            @Override
            public void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId,
                                              boolean inherit) {
            }

            @Override
            public boolean inheritPermissionsIncludingDeleted(UUID companyId, ResourceType type,
                                                              UUID resourceId) {
                return false;
            }
        };

        assertThat(reader.inheritPermissionsIncludingDeleted(COMPANY, ResourceType.DOCUMENT, NODE))
                .isFalse();
    }

    private static NodeInheritanceReader readerCounting(AtomicInteger filteredReads) {
        return new NodeInheritanceReader() {
            @Override
            public boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId) {
                filteredReads.incrementAndGet();
                return true;
            }

            @Override
            public List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId) {
                return List.of();
            }

            @Override
            public void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId,
                                              boolean inherit) {
            }
        };
    }
}
