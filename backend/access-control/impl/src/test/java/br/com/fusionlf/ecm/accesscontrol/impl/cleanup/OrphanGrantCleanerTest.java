package br.com.fusionlf.ecm.accesscontrol.impl.cleanup;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrphanGrantCleanerTest {

    @Mock
    private NodeGrantRepository repository;
    @Mock
    private NodeGrantService grantService;

    @InjectMocks
    private OrphanGrantCleaner cleaner;

    @Test
    @DisplayName("S1: all grants valid -> zero orphans")
    void whenNoOrphan_thenZero() throws Exception {
        UUID companyId = UUID.randomUUID();
        doReturn(List.of()).when(repository).findOrphanResourceIds(eq(companyId), any(), anyInt());

        assertThat(cleaner.detectOrphans(companyId, 500)).isEmpty();
    }

    @Test
    @DisplayName("S2: resource hard-deleted -> orphan detected per type")
    void whenResourceDeleted_thenOrphanDetected() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID orphanFolder = UUID.randomUUID();
        doReturn(List.of(orphanFolder)).when(repository)
                .findOrphanResourceIds(companyId, ResourceType.FOLDER, 500);
        doReturn(List.of()).when(repository)
                .findOrphanResourceIds(companyId, ResourceType.DOCUMENT, 500);

        Map<ResourceType, List<UUID>> orphans = cleaner.detectOrphans(companyId, 500);

        assertThat(orphans).containsOnlyKeys(ResourceType.FOLDER);
        assertThat(orphans.get(ResourceType.FOLDER)).containsExactly(orphanFolder);
    }

    @Test
    @DisplayName("S3: E8 purge reuses deleteAllForResources per type")
    void whenPurge_thenGrantsRemoved() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID folderId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();

        int purged = cleaner.purgeOrphans(companyId,
                Map.of(ResourceType.FOLDER, List.of(folderId), ResourceType.DOCUMENT, List.of(docId)));

        assertThat(purged).isEqualTo(2);
        verify(grantService).deleteAllForResources(companyId, ResourceType.FOLDER, List.of(folderId));
        verify(grantService).deleteAllForResources(companyId, ResourceType.DOCUMENT, List.of(docId));
    }

    @Test
    @DisplayName("empty input -> no-op without touching grants")
    void whenEmpty_thenNoOp() throws Exception {
        assertThat(cleaner.purgeOrphans(UUID.randomUUID(), Map.of())).isZero();
        verify(grantService, never()).deleteAllForResources(any(), any(), any());
    }
}
