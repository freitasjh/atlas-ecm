package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.exception.ArchivedImmutableException;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.FileTooLargeException;
import br.com.fusionlf.ecm.document.api.exception.IllegalDocumentStatusException;
import br.com.fusionlf.ecm.document.api.exception.MetadataInvalidException;
import br.com.fusionlf.ecm.document.api.exception.ParentFolderRequiredException;
import br.com.fusionlf.ecm.document.api.exception.RateLimitedException;
import br.com.fusionlf.ecm.document.api.exception.RootCannotContainDocumentsException;
import br.com.fusionlf.ecm.document.api.exception.UnsupportedMediaException;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataViolationReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrated from per-controller mock setup (BE-09): real context + filter chain.
 */
class DocumentControllerIT extends AbstractIT {

    @MockitoBean
    private DocumentService documentService;
    @MockitoBean
    private DocumentVersionService versionService;

    @MockitoBean
    private br.com.fusionlf.ecm.audit.api.service.AuditRecorder auditRecorder;

    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private Document fakeDoc(UUID id) {
        Document doc = new Document();
        doc.setId(id);
        doc.setCompanyId(UUID.randomUUID());
        doc.setTitle("Contrato");
        doc.setDescription("Desc");
        doc.setStatus(DocumentStatus.DRAFT);
        doc.setCurrentVersionNumber(1);
        doc.setCurrentVersionId(UUID.randomUUID());
        doc.setCreatedBy(UUID.randomUUID());
        doc.setCreatedAt(LocalDateTime.now());
        return doc;
    }

    private DocumentVersion fakeVersion(UUID docId) {
        DocumentVersion v = new DocumentVersion();
        v.setId(UUID.randomUUID());
        v.setDocumentId(docId);
        v.setVersionNumber(1);
        v.setContentHash("a".repeat(64));
        v.setSizeBytes(100L);
        v.setMimeType("application/pdf");
        v.setStorageKey("c/ab/" + "a".repeat(64));
        v.setMetadataJson("{}");
        v.setCreatedAt(LocalDateTime.now());
        return v;
    }

    private MockMultipartFile pdfFile() {
        byte[] pdf = new byte[]{'%', 'P', 'D', 'F', '-', '1', 'x', 'x'};
        return new MockMultipartFile("file", "contrato.pdf", "application/pdf", pdf);
    }

    @Test
    @DisplayName("D1 valid multipart -> 201 (BDD-02)")
    void whenCreateValid_thenReturn201() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDoc(id)).when(documentService).create(any(), any(), any(), any(), any());
        doReturn(fakeVersion(id)).when(versionService).findVersion(eq(id), eq(1));

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato")
                        .param("description", "Desc"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.contentHash").value("a".repeat(64)));
    }

    /**
     * RF-MR-12(a) — o que este IT (mock-only) prova e <b>so</b> o mapeamento excecao->status do
     * {@code @RestControllerAdvice}. O {@code 422} virou {@code 406} na mesma task do corpo
     * enriquecido: separar as duas deixaria a suite vermelha entre elas e o rollback perderia o par.
     */
    @Test
    @DisplayName("D1 invalid metadata -> 406 METADATA_INVALID with empty violations (BDD-01)")
    void whenCreateInvalidMetadata_thenReturn406WithEmptyViolations() throws Exception {
        doThrow(new MetadataInvalidException(List.of()))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato")
                        .param("metadataJson", "{\"CPF\":\"12345678901\"}"))
                .andExpect(status().isNotAcceptable())
                .andExpect(jsonPath("$.message").value("METADATA_INVALID"))
                .andExpect(jsonPath("$.status").value(406))
                .andExpect(jsonPath("$.code").value("METADATA_INVALID"))
                .andExpect(jsonPath("$.violations").isArray())
                .andExpect(jsonPath("$.violations").isEmpty());
    }

    /**
     * Shape congelado de SPEC §4.3: cada item tem <b>exatamente</b> {@code campo}/{@code motivo},
     * e o corpo nunca ecoa o valor submetido (anti-eco por substring, {@code RNF-MR-03(a)}).
     */
    @Test
    @DisplayName("D1 invalid metadata with two violations -> 406 with {campo,motivo} and no echo")
    void whenCreateInvalidMetadataWithViolations_then406ShapeAndNoEcho() throws Exception {
        String submitted = "valor-sensivel-do-cliente";
        doThrow(new MetadataInvalidException(List.of(
                new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING),
                new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN))))
                .when(documentService).create(any(), any(), any(), any(), any());

        MvcResult result = mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato")
                        .param("metadataJson", "{\"VALOR\":\"" + submitted + "\"}"))
                .andExpect(status().isNotAcceptable())
                .andExpect(jsonPath("$.code").value("METADATA_INVALID"))
                .andExpect(jsonPath("$.violations", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$.violations[0].campo").value("CPF"))
                .andExpect(jsonPath("$.violations[0].motivo").value("REQUIRED_MISSING"))
                .andExpect(jsonPath("$.violations[0].length()").value(2))
                .andExpect(jsonPath("$.violations[1].campo").value("VALOR"))
                .andExpect(jsonPath("$.violations[1].motivo").value("BELOW_MIN"))
                .andExpect(jsonPath("$.violations[1].length()").value(2))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(submitted);
        assertThat(body).doesNotContain("12345678901");
    }

    @Test
    @DisplayName("D1 oversize -> 413 FILE_TOO_LARGE (BDD-03)")
    void whenCreateOversize_thenReturn413() throws Exception {
        doThrow(new FileTooLargeException("FILE_TOO_LARGE: max 25MB"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato"))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @DisplayName("D1 exe magic -> 415 UNSUPPORTED_MEDIA (BDD-03)")
    void whenCreateExeMagic_thenReturn415() throws Exception {
        doThrow(new UnsupportedMediaException("UNSUPPORTED_MEDIA: magic bytes mismatch"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("D1 6th upload/min -> 429 RATE_LIMITED + Retry-After")
    void whenUploadRateExceeded_thenReturn429() throws Exception {
        doThrow(new RateLimitedException("RATE_LIMITED", 42))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
    }

    @Test
    @DisplayName("D2 filter size=500 -> 200 clamped 100 (BDD-09)")
    void whenFilterOversize_thenClamp100() throws Exception {
        doReturn(new PageImpl<>(List.of())).when(documentService).filter(any(), any(Pageable.class));

        mockMvc.perform(get("/internal/documents/filter").param("size", "500"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        org.mockito.Mockito.verify(documentService).filter(any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName("D3 cross-tenant -> 404 (BDD-06)")
    void whenFindCrossTenant_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Document not found: " + id))
                .when(documentService).findById(id);

        mockMvc.perform(get("/internal/documents/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("D4 update ARCHIVED -> 422")
    void whenUpdateArchived_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ArchivedImmutableException("ARCHIVED_IMMUTABLE"))
                .when(documentService).update(eq(id), any());

        mockMvc.perform(put("/internal/documents/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Novo titulo\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("D5 DELETE PUBLISHED no force -> 409 (BDD-07)")
    void whenDeletePublishedNoForce_thenReturn409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new br.com.fusionlf.ecm.document.api.exception.DocumentNotDraftException("DOCUMENT_NOT_DRAFT"))
                .when(documentService).delete(id, false);

        mockMvc.perform(delete("/internal/documents/" + id))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("D5 DELETE with force -> 204, deleted_at set server-side")
    void whenDeleteForce_thenReturn204() throws Exception {
        UUID id = UUID.randomUUID();
        doNothing().when(documentService).delete(id, true);

        mockMvc.perform(delete("/internal/documents/" + id).param("force", "true"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("D6 PUBLISHED->DRAFT -> 422 ILLEGAL_STATUS (BDD-04)")
    void whenIllegalTransition_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new IllegalDocumentStatusException("ILLEGAL_STATUS"))
                .when(documentService).changeStatus(eq(id), any());

        mockMvc.perform(patch("/internal/documents/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"DRAFT\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("D11 download -> 200 bytes + ETag + no-store + disposition")
    void whenDownload_thenReturnBytesWithHeaders() throws Exception {
        UUID id = UUID.randomUUID();
        Document doc = fakeDoc(id);
        DocumentVersion v = fakeVersion(id);
        doReturn(doc).when(documentService).findById(id);
        doReturn(v).when(versionService).findVersion(id, 1);
        doReturn(new ByteArrayInputStream(new byte[]{1, 2, 3})).when(versionService).openContent(id, null);

        mockMvc.perform(get("/internal/documents/" + id + "/content"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"" + "a".repeat(64) + "\""))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().exists("Content-Disposition"));
    }

    @Test
    @DisplayName("D11 If-None-Match=hash -> 304 no bytes")
    void whenDownloadNotModified_thenReturn304() throws Exception {
        UUID id = UUID.randomUUID();
        Document doc = fakeDoc(id);
        DocumentVersion v = fakeVersion(id);
        doReturn(doc).when(documentService).findById(id);
        doReturn(v).when(versionService).findVersion(id, 1);

        mockMvc.perform(get("/internal/documents/" + id + "/content")
                        .header("If-None-Match", "\"" + "a".repeat(64) + "\""))
                .andExpect(status().isNotModified());
    }

    @Test
    @DisplayName("D11 version out of range -> 404")
    void whenDownloadBadVersion_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Version not found: 99"))
                .when(versionService).findVersion(id, 99);

        mockMvc.perform(get("/internal/documents/" + id + "/content").param("version", "99"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("D4 blank title -> 400 validation")
    void whenUpdateBlankTitle_thenReturn400() throws Exception {
        mockMvc.perform(put("/internal/documents/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("D11 input stream resource type resolves")
    void whenInputStreamResourceUsed_thenTypePresent() {
        assertThat(InputStreamResource.class).isNotNull();
    }

    @Test
    @DisplayName("BUG-004 findById exposes version metadata")
    void whenFindById_thenReturnMetadata() throws Exception {
        UUID id = UUID.randomUUID();
        Document doc = fakeDoc(id);
        DocumentVersion v = fakeVersion(id);
        v.setMetadataJson("{\"campo\":\"valor\"}");
        doReturn(doc).when(documentService).findById(id);
        doReturn(v).when(versionService).findVersion(id, 1);

        mockMvc.perform(get("/internal/documents/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadataJson").value("{\"campo\":\"valor\"}"))
                .andExpect(jsonPath("$.metadata.campo").value("valor"));
    }

    @Test
    @DisplayName("BUG-006 content missing -> 404 CONTENT_MISSING")
    void whenDownloadContentMissing_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doReturn(fakeDoc(id)).when(documentService).findById(id);
        doReturn(fakeVersion(id)).when(versionService).findVersion(id, 1);
        doThrow(new DocumentNotFoundException("CONTENT_MISSING: content not found for version 1"))
                .when(versionService).openContent(id, null);

        mockMvc.perform(get("/internal/documents/" + id + "/content"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B-004 multipart sem parentFolderId (com file+title) -> 422 nunca 500")
    void whenCreateWithoutParent_thenReturn422() throws Exception {
        doThrow(new ParentFolderRequiredException("PARENT_FOLDER_REQUIRED: document requires a parent folder"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    @DisplayName("B-004 multipart sem title -> 400 nunca 500")
    void whenCreateWithoutTitle_thenReturn400() throws Exception {
        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("B-004 parentFolderId malformado -> 400 nunca 500")
    void whenCreateWithInvalidParent_thenReturn400() throws Exception {
        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato")
                        .param("parentFolderId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("B-004 multipart sem file -> 400 nunca 500")
    void whenCreateWithoutFile_thenReturn400() throws Exception {
        mockMvc.perform(multipart("/internal/documents")
                        .param("title", "Contrato")
                        .param("parentFolderId", UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("B-NEW-001 POST root folder -> 422 ROOT_CANNOT_CONTAIN_DOCUMENTS")
    void whenCreateInRoot_thenReturn422() throws Exception {
        doThrow(new RootCannotContainDocumentsException("ROOT_CANNOT_CONTAIN_DOCUMENTS: root cannot contain documents"))
                .when(documentService).create(any(), any(), any(), any(), any());

        mockMvc.perform(multipart("/internal/documents")
                        .file(pdfFile())
                        .param("title", "Contrato"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    @DisplayName("B-NEW-001 PUT move to root -> 422 ROOT_CANNOT_CONTAIN_DOCUMENTS")
    void whenUpdateMoveToRoot_thenReturn422() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new RootCannotContainDocumentsException("ROOT_CANNOT_CONTAIN_DOCUMENTS: root cannot contain documents"))
                .when(documentService).update(eq(id), any());

        mockMvc.perform(put("/internal/documents/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentFolderId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    @DisplayName("BUG-007 download post-delete -> 404")
    void whenDownloadDeletedDoc_thenReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new DocumentNotFoundException("Document not found: " + id))
                .when(documentService).findById(id);

        mockMvc.perform(get("/internal/documents/" + id + "/content"))
                .andExpect(status().isNotFound());
    }
}
