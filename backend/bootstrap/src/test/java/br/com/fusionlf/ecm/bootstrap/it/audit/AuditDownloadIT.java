package br.com.fusionlf.ecm.bootstrap.it.audit;

import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.DocumentDownloadAuditService;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.exception.DocumentNotFoundException;
import br.com.fusionlf.ecm.document.api.service.DocumentService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.junit.jupiter.api.AfterEach;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-10 batch 6 / COV-008 (ADR-002 section 3.4): the audited download. A 200
 * writes exactly one {@code DOCUMENT_DOWNLOADED} row in its own short write
 * transaction before any byte is delivered; a 304 and a storage failure write
 * zero rows; a recorder failure answers 503 with zero content bytes and the
 * opened stream closed. Response headers of the error paths carry no content
 * bytes; the asserted zero is the response body of the mocked content.
 */
@Import(AuditDownloadIT.FailingRecorder.class)
class AuditDownloadIT extends AbstractIT {

    private static final byte[] CONTENT = {9, 8, 7, 6};
    private static final String HASH = "a".repeat(64);

    private static final AtomicBoolean FAIL_NEXT = new AtomicBoolean();

    @MockitoBean
    private DocumentService documentService;

    @MockitoBean
    private DocumentVersionService versionService;

    /** Real recorder behind the switch: healthy by default, forced to fail per test. */
    @MockitoSpyBean
    @Qualifier("auditRecorderImpl")
    private AuditRecorder auditRecorder;

    @Autowired
    private DocumentDownloadAuditService downloadAuditService;

    /**
     * Batch 7.1: the download proof is invoked on the version-service port
     * ({@code recordDownload}), which is mocked in this IT -- so the mock
     * must delegate to the real typed boundary for the 200/503 COV-008
     * assertions to observe the real recorder (healthy or forced to fail).
     */
    @BeforeEach
    void wireRealDownloadBoundary() {
        doAnswer(invocation -> {
            downloadAuditService.recordDownload(null, invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(versionService).recordDownload(any(), anyInt());
    }

    @BeforeEach
    void setUp() {
        seedSecureAclFixture();
        FAIL_NEXT.set(false);
    }

    @AfterEach
    void restoreRecorder() {
        FAIL_NEXT.set(false);
    }

    @Test
    @DisplayName("COV-008 S1: download 200 -> bytes + exactly 1 DOCUMENT_DOWNLOADED with actor/resource/IP")
    void whenDownload200_thenOneEventWithActorResourceAndIp() throws Exception {
        UUID id = UUID.randomUUID();
        stubDocument(id);
        doReturn(new ByteArrayInputStream(CONTENT)).when(versionService).openContent(id, null);

        mockMvc.perform(get("/internal/documents/" + id + "/content")
                .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"" + HASH + "\""))
                .andExpect(content().bytes(CONTENT));

        assertThat(countDownloaded(id)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_user_id FROM audit_event WHERE action = 'DOCUMENT_DOWNLOADED' AND resource_id = ?",
                UUID.class, id)).isEqualTo(FIXTURE_ADMIN_USER);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT actor_company_user_id FROM audit_event WHERE action = 'DOCUMENT_DOWNLOADED' AND resource_id = ?",
                UUID.class, id)).isEqualTo(FIXTURE_ADMIN_MEMBERSHIP);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT client_ip::text FROM audit_event WHERE action = 'DOCUMENT_DOWNLOADED' AND resource_id = ?",
                String.class, id)).isNotBlank();
    }

    @Test
    @DisplayName("COV-008 S2a: If-None-Match hitting the ETag -> 304 and zero events")
    void whenDownloadNotModified_then304AndZeroEvents() throws Exception {
        UUID id = UUID.randomUUID();
        stubDocument(id);

        mockMvc.perform(get("/internal/documents/" + id + "/content")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN"))
                        .header("If-None-Match", "\"" + HASH + "\""))
                .andExpect(status().isNotModified());

        assertThat(countDownloaded(id)).isZero();
    }

    @Test
    @DisplayName("COV-008 S2b: storage failure on openContent -> CONTENT_MISSING, zero events, zero content bytes")
    void whenStorageFails_thenZeroEventsAndZeroContentBytes() throws Exception {
        UUID id = UUID.randomUUID();
        stubDocument(id);
        doThrow(new DocumentNotFoundException("CONTENT_MISSING: content not found for version 1"))
                .when(versionService).openContent(id, null);

        String body = mockMvc.perform(get("/internal/documents/" + id + "/content")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(new String(CONTENT));
        assertThat(countDownloaded(id)).isZero();
    }

    @Test
    @DisplayName("COV-008 S3: recorder failing -> 503, zero content bytes, opened stream closed, zero rows")
    void whenRecorderFails_then503WithoutBytesAndStreamClosed() throws Exception {
        UUID id = UUID.randomUUID();
        stubDocument(id);
        CloseTrackingInputStream stream = new CloseTrackingInputStream(CONTENT);
        doReturn(stream).when(versionService).openContent(id, null);
        FAIL_NEXT.set(true);

        String body = mockMvc.perform(get("/internal/documents/" + id + "/content")
                        .header("Authorization", bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP, "COMPANY_ADMIN")))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();

        // Zero CONTENT bytes: the 503 narrative body ({message,status}) is the error
        // contract, never document content. Asserted by bytes, not by text search:
        // the mocked content is non-UTF8 bytes (9,8,7,6) that a String could corrupt.
        assertThat(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain(CONTENT);
        assertThat(body).doesNotContain(new String(CONTENT));
        assertThat(stream.closed()).as("opened stream must be closed before the 503").isTrue();
        assertThat(countDownloaded(id)).isZero();
    }

    private void stubDocument(UUID id) {
        Document doc = new Document();
        doc.setId(id);
        doc.setCompanyId(FIXTURE_COMPANY);
        doc.setTitle("Contrato auditado");
        doc.setStatus(DocumentStatus.DRAFT);
        doc.setCurrentVersionNumber(1);
        doc.setCurrentVersionId(UUID.randomUUID());
        doc.setCreatedBy(FIXTURE_ADMIN_USER);
        doc.setCreatedAt(LocalDateTime.now());
        DocumentVersion version = new DocumentVersion();
        version.setId(UUID.randomUUID());
        version.setDocumentId(id);
        version.setVersionNumber(1);
        version.setContentHash(HASH);
        version.setSizeBytes((long) CONTENT.length);
        version.setMimeType("application/pdf");
        version.setStorageKey("c/ab/" + HASH);
        version.setMetadataJson("{}");
        version.setCreatedAt(LocalDateTime.now());
        doReturn(doc).when(documentService).findById(id);
        doReturn(version).when(versionService).findVersion(id, 1);
    }

    private int countDownloaded(UUID documentId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action = 'DOCUMENT_DOWNLOADED' AND resource_id = ?",
                Integer.class, documentId);
    }

    /** InputStream that records close() so the fail-closed path is observable. */
    private static final class CloseTrackingInputStream extends InputStream {

        private final ByteArrayInputStream delegate;
        private final AtomicBoolean closed = new AtomicBoolean();

        private CloseTrackingInputStream(byte[] bytes) {
            this.delegate = new ByteArrayInputStream(bytes);
        }

        boolean closed() {
            return closed.get();
        }

        @Override
        public int read() {
            return delegate.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            return delegate.read(b, off, len);
        }

        @Override
        public void close() throws java.io.IOException {
            closed.set(true);
            delegate.close();
        }
    }

    /**
     * Failure switch over the real recorder bean: {@code @Primary} delegates to
     * the real spy until a test flips FAIL_NEXT, so exactly the audited download
     * fails while every other write audit keeps the real (unproxied) behaviour.
     * The flag lives in the test class and is reset by {@code setUp} and by
     * {@code @AfterEach} so a failing test can never poison the shared context.
     */
    @TestConfiguration
    static class FailingRecorder {

        @Bean
        @Primary
        AuditRecorder failingAuditRecorder(@Qualifier("auditRecorderImpl") AuditRecorder delegate) {
            return draft -> {
                if (FAIL_NEXT.get()) {
                    throw new AuditUnavailableException("forced recorder failure (AuditDownloadIT)");
                }
                ((AuditRecorder) AopTestUtils.getTargetObject(delegate)).record(draft);
            };
        }
    }
}
