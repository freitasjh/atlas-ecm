package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.RateLimitedException;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-09): real context + filter chain.
 */
class DocumentVersionControllerIT extends AbstractIT {

    @BeforeEach
    void seedAclFixture() {
        seedSecureAclFixture();
    }

    @MockitoBean
    private DocumentVersionService versionService;

    private DocumentVersion fakeVersion(UUID docId, int number, String hash) {
        DocumentVersion v = new DocumentVersion();
        v.setId(UUID.randomUUID());
        v.setDocumentId(docId);
        v.setVersionNumber(number);
        v.setContentHash(hash);
        v.setSizeBytes(100L);
        v.setMimeType("application/pdf");
        v.setStorageKey("c/ab/" + hash);
        v.setMetadataJson("{}");
        v.setCreatedAt(LocalDateTime.now());
        return v;
    }

    private MockMultipartFile pdfFile() {
        return new MockMultipartFile("file", "v2.pdf", "application/pdf",
                new byte[]{'%', 'P', 'D', 'F', '-', '1', 'x', 'x'});
    }

    @Test
    @DisplayName("D7 new version -> 201 with deduped flag")
    void whenCreateVersion_thenReturn201() throws Exception {
        UUID docId = UUID.randomUUID();
        doReturn(fakeVersion(docId, 2, "b".repeat(64)))
                .when(versionService).createVersion(eq(docId), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents/" + docId + "/versions").file(pdfFile()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.contentHash").value("b".repeat(64)));
    }

    @Test
    @DisplayName("D7 on ARCHIVED -> 422 ARCHIVED_IMMUTABLE (BDD-04)")
    void whenCreateVersionArchived_thenReturn422() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new ArchivedImmutableException("ARCHIVED_IMMUTABLE"))
                .when(versionService).createVersion(eq(docId), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents/" + docId + "/versions").file(pdfFile()))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("D7 rate exceeded -> 429 + Retry-After")
    void whenCreateVersionRateLimited_thenReturn429() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new RateLimitedException("RATE_LIMITED", 30))
                .when(versionService).createVersion(eq(docId), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents/" + docId + "/versions").file(pdfFile()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "30"));
    }

    @Test
    @DisplayName("D8 list versions -> 200 desc (no storage_key leak)")
    void whenListVersions_thenReturn200WithoutStorageKey() throws Exception {
        UUID docId = UUID.randomUUID();
        doReturn(new PageImpl<>(List.of(fakeVersion(docId, 2, "c".repeat(64)),
                fakeVersion(docId, 1, "d".repeat(64)))))
                .when(versionService).listVersions(eq(docId), any(Pageable.class));

        mockMvc.perform(get("/internal/documents/" + docId + "/versions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].version").value(2))
                .andExpect(jsonPath("$.content[0].storageKey").doesNotExist());
    }

    @Test
    @DisplayName("D9 get version -> 200; out of range -> 404")
    void whenFindVersion_thenReturn200() throws Exception {
        UUID docId = UUID.randomUUID();
        doReturn(fakeVersion(docId, 1, "e".repeat(64)))
                .when(versionService).findVersion(docId, 1);

        mockMvc.perform(get("/internal/documents/" + docId + "/versions/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    @DisplayName("D9 out of range -> 404")
    void whenFindVersionMissing_thenReturn404() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Version not found: 99"))
                .when(versionService).findVersion(docId, 99);

        mockMvc.perform(get("/internal/documents/" + docId + "/versions/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("D10 restore v1 -> 201 v3 same hash (BDD-05)")
    void whenRestoreV1_thenReturn201SameHash() throws Exception {
        UUID docId = UUID.randomUUID();
        String hash = "f".repeat(64);
        doReturn(fakeVersion(docId, 3, hash)).when(versionService).restore(docId, 1);

        mockMvc.perform(post("/internal/documents/" + docId + "/versions/1/restore"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.contentHash").value(hash));
    }

    @Test
    @DisplayName("D10 restore on ARCHIVED -> 422")
    void whenRestoreArchived_thenReturn422() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new ArchivedImmutableException("ARCHIVED_IMMUTABLE"))
                .when(versionService).restore(docId, 1);

        mockMvc.perform(post("/internal/documents/" + docId + "/versions/1/restore"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("D8 cross-tenant doc -> 404 (BDD-06)")
    void whenListCrossTenant_thenReturn404() throws Exception {
        UUID docId = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Document not found: " + docId))
                .when(versionService).listVersions(eq(docId), any(Pageable.class));

        mockMvc.perform(get("/internal/documents/" + docId + "/versions"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("BUG-005 metadata-only without file -> 201 (option A)")
    void whenCreateVersionMetadataOnly_thenReturn201() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentVersion created = fakeVersion(docId, 2, "b".repeat(64));
        created.setMetadataJson("{\"k\":\"v\"}");
        doReturn(created).when(versionService).createMetadataOnlyVersion(eq(docId), any());

        mockMvc.perform(multipart("/internal/documents/" + docId + "/versions")
                        .param("metadataJson", "{\"k\":\"v\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.metadataJson").value("{\"k\":\"v\"}"))
                .andExpect(jsonPath("$.metadata.k").value("v"));
    }
}
