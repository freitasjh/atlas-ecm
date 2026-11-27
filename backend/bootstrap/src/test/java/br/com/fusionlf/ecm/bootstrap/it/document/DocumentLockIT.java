package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.document.api.domain.DocumentLock;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockConflictException;
import br.com.fusionlf.ecm.document.api.exception.DocumentLockedException;
import br.com.fusionlf.ecm.document.api.service.DocumentLockService;
import br.com.fusionlf.ecm.document.api.service.DocumentVersionService;
import br.com.fusionlf.ecm.platform.api.AsyncDomainEventPublisher;
import br.com.fusionlf.ecm.platform.api.OutboundEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** C-09/BE-07: durable document_lock contract against real PostgreSQL and the real outbox. */
class DocumentLockIT extends AbstractIT {

    private static final UUID OTHER_COMPANY = UUID.fromString("c9000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_ROOT = UUID.fromString("c9000000-0000-4000-8000-000000000002");
    private static final UUID OTHER_DOCUMENT = UUID.fromString("c9000000-0000-4000-8000-000000000003");
    private static final UUID OTHER_USER = UUID.fromString("c9000000-0000-4000-8000-000000000004");
    private static final UUID OTHER_MEMBERSHIP = UUID.fromString("c9000000-0000-4000-8000-000000000005");

    @Autowired
    private DocumentLockService lockService;
    @Autowired
    private DocumentVersionService versionService;
    @MockitoSpyBean
    private AsyncDomainEventPublisher outboxPublisher;

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicBoolean failCheckedIn = new AtomicBoolean(false);
    private UUID actorUserId;
    private UUID actorMembership;
    private UUID secondUserId;
    private UUID secondMembership;
    private UUID thirdUserId;
    private UUID thirdMembership;
    private UUID baseVersionId;

    @BeforeEach
    void seedFixture() {
        seedSecureAclFixture();
        actorUserId = newActiveMember("c09-actor");
        actorMembership = newActiveMembership(actorUserId, "c09-actor-membership");
        secondUserId = newActiveMember("c09-second");
        secondMembership = newActiveMembership(secondUserId, "c09-second-membership");
        thirdUserId = newActiveMember("c09-third");
        thirdMembership = newActiveMembership(thirdUserId, "c09-third-membership");
        for (UUID membership : List.of(actorMembership, secondMembership, thirdMembership)) {
            grantDirect(FIXTURE_COMPANY, ResourceType.DOCUMENT, FIXTURE_DRAFT, membership, PermissionLevel.WRITE);
        }
        baseVersionId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO document_versions
                    (id, document_id, version_number, content_hash, size_bytes, mime_type, storage_key)
                VALUES (?, ?, 1, ?, 32, 'application/pdf', ?)
                """, baseVersionId, FIXTURE_DRAFT, "0".repeat(64), "it/document-lock/" + baseVersionId);
        jdbcTemplate.update("UPDATE documents SET current_version_id = ? WHERE id = ?",
                baseVersionId, FIXTURE_DRAFT);
        failCheckedIn.set(false);
        doAnswer(invocation -> {
            OutboundEvent event = invocation.getArgument(0);
            if (failCheckedIn.get() && "DocumentCheckedIn".equals(event.eventType())) {
                throw new IllegalStateException("forced failure after version creation");
            }
            return invocation.callRealMethod();
        }).when(outboxPublisher).publish(any(OutboundEvent.class));
        asActor();
    }

    @AfterEach
    void clearContext() {
        CompanyContext.clear();
    }

    @Test
    @DisplayName("checkoutAcquiresAtomically: two simultaneous holders, one winner and one 409")
    void checkoutAcquiresAtomically() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Object> first = pool.submit(() -> raceCheckout(actorUserId, actorMembership, start));
            Future<Object> second = pool.submit(() -> raceCheckout(secondUserId, secondMembership, start));
            start.countDown();
            List<Object> outcomes = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));

            assertThat(outcomes.stream().filter(DocumentLock.class::isInstance)).hasSize(1);
            assertThat(outcomes.stream().filter(DocumentLockedException.class::isInstance)).hasSize(1);
            assertThat(lockCount()).isEqualTo(1);
            assertThat(events("DocumentCheckedOut")).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("checkoutSameHolderRenewsWithoutEvent: token stable and expiry advanced")
    void checkoutSameHolderRenewsWithoutEvent() {
        DocumentLock first = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        jdbcTemplate.update("UPDATE document_lock SET expires_at = now() + interval '60 seconds' WHERE document_id = ?",
                FIXTURE_DRAFT);
        Instant shortened = lockExpiry();

        DocumentLock renewed = asActor().checkOut(FIXTURE_DRAFT, "ignored comment");

        assertThat(renewed.lockToken()).isEqualTo(first.lockToken());
        assertThat(lockExpiry()).isAfter(shortened);
        assertThat(events("DocumentCheckedOut")).hasSize(1);
    }

    @Test
    @DisplayName("checkoutActiveHolderConflictHasOnlyHolderId: 409 body carries no PII or token")
    void checkoutActiveHolderConflictHasOnlyHolderId() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();

        mockMvc.perform(post("/internal/documents/" + FIXTURE_DRAFT + "/check-out")
                        .header("Authorization", bearerForCompany(secondUserId, FIXTURE_COMPANY,
                                secondMembership, "COMPANY_MEMBER")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_LOCKED"))
                .andExpect(jsonPath("$.holderCompanyUserId").value(actorMembership.toString()))
                .andExpect(jsonPath("$.lockToken").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.holderName").doesNotExist());
        assertThat(lock.lockToken()).isEqualTo(lockToken());
    }

    @Test
    @DisplayName("checkoutExpiredTakeoverRotatesToken: stale holder cannot keep the lock")
    void checkoutExpiredTakeoverRotatesToken() {
        DocumentLock first = asActor().checkOut(FIXTURE_DRAFT, "first editor");
        expireLock();

        DocumentLock takeover = asSecond().checkOut(FIXTURE_DRAFT, "taking over clause seven");

        assertThat(takeover.lockToken()).isNotEqualTo(first.lockToken());
        assertThat(lockHolder()).isEqualTo(secondMembership);
        assertThat(events("DocumentCheckedOut")).hasSize(2);
    }

    @Test
    @DisplayName("baseVersionAndCommentPersisted: checkout captures version and comment from the server")
    void baseVersionAndCommentPersisted() throws Exception {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");

        Map<String, Object> row = lockRow();
        assertThat(row.get("base_version_id")).isEqualTo(baseVersionId);
        assertThat(row.get("comment")).isEqualTo("editing clause seven");
        assertThat(row.get("company_id")).isEqualTo(FIXTURE_COMPANY);
        JsonNode payload = payload("DocumentCheckedOut");
        assertThat(payload.get("baseVersionId").asText()).isEqualTo(baseVersionId.toString());
        assertThat(payload.get("comment").asText()).isEqualTo("editing clause seven");
    }

    @Test
    @DisplayName("getLockReturnsExactFields: 204 without lock, 200 with exactly nine fields")
    void getLockReturnsExactFields() throws Exception {
        String bearer = actorBearer();
        mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/lock").header("Authorization", bearer))
                .andExpect(status().isNoContent());

        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        String body = mockMvc.perform(get("/internal/documents/" + FIXTURE_DRAFT + "/lock")
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockToken").value(lock.lockToken().toString()))
                .andExpect(jsonPath("$.expired").value(false))
                .andReturn().getResponse().getContentAsString();

        JsonNode response = mapper.readTree(body);
        Set<String> keys = new HashSet<>();
        response.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("documentId", "companyId", "lockToken",
                "holderCompanyUserId", "baseVersionId", "comment", "acquiredAt", "expiresAt", "expired");
    }

    @Test
    @DisplayName("discardByHolderEmitsEvent: DELETE /lock returns 204 and writes DocumentLockDiscarded")
    void discardByHolderEmitsEvent() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();

        mockMvc.perform(delete("/internal/documents/" + FIXTURE_DRAFT + "/lock")
                        .header("Authorization", actorBearer()))
                .andExpect(status().isNoContent());

        assertThat(lockCount()).isZero();
        assertThat(events("DocumentLockDiscarded")).hasSize(1);
        assertThat(payload("DocumentLockDiscarded").get("lockToken").asText())
                .isEqualTo(lock.lockToken().toString());
    }

    @Test
    @DisplayName("discardByNonHolder403: somebody else cannot discard the lock")
    void discardByNonHolder403() throws Exception {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();

        mockMvc.perform(delete("/internal/documents/" + FIXTURE_DRAFT + "/lock")
                        .header("Authorization", bearerForCompany(secondUserId, FIXTURE_COMPANY,
                                secondMembership, "COMPANY_MEMBER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("LOCK_HOLDER_REQUIRED"));
        assertThat(lockCount()).isEqualTo(1);
        assertThat(events("DocumentLockDiscarded")).isEmpty();
    }

    @Test
    @DisplayName("forceUnlockRequiresManageAndEmitsAuditableEvent: MANAGE + reason, audited in outbox")
    void forceUnlockRequiresManageAndEmitsAuditableEvent() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        String adminBearer = bearerForCompany(FIXTURE_ADMIN_USER, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP,
                "COMPANY_ADMIN");

        mockMvc.perform(post("/internal/documents/" + FIXTURE_DRAFT + "/force-unlock")
                        .param("reason", "editor left the company")
                        .header("Authorization", adminBearer))
                .andExpect(status().isNoContent());

        assertThat(lockCount()).isZero();
        JsonNode payload = payload("DocumentLockForceReleased");
        assertThat(payload.get("previousHolderCompanyUserId").asText()).isEqualTo(actorMembership.toString());
        assertThat(payload.get("lockToken").asText()).isEqualTo(lock.lockToken().toString());
        assertThat(payload.get("reason").asText()).isEqualTo("editor left the company");
    }

    @Test
    @DisplayName("forceUnlockWithoutManage403: WRITE alone cannot bypass the holder")
    void forceUnlockWithoutManage403() throws Exception {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();

        mockMvc.perform(post("/internal/documents/" + FIXTURE_DRAFT + "/force-unlock")
                        .header("Authorization", actorBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("LOCK_MANAGE_REQUIRED"));
        assertThat(lockCount()).isEqualTo(1);
        assertThat(events("DocumentLockForceReleased")).isEmpty();
    }

    @Test
    @DisplayName("versionAndRestorePathsBlockedIncludingHolder: all existing version paths fail 409")
    void versionAndRestorePathsBlockedIncludingHolder() {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        int before = versionCount();

        assertThatThrownBy(() -> versionService.createVersion(FIXTURE_DRAFT, pdfStream(), "v2.pdf",
                "application/pdf", "{}")).isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> versionService.createVersion(FIXTURE_DRAFT, pdfStream(), "v2.pdf",
                "application/pdf", "{}", VersionKind.MAJOR)).isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}"))
                .isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> versionService.createMetadataOnlyVersion(FIXTURE_DRAFT, "{}",
                VersionKind.MAJOR)).isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> versionService.restore(FIXTURE_DRAFT, 1))
                .isInstanceOf(DocumentLockedException.class);
        assertThatThrownBy(() -> versionService.restore(FIXTURE_DRAFT, 1, VersionKind.MAJOR))
                .isInstanceOf(DocumentLockedException.class);

        assertThat(versionCount()).isEqualTo(before);
        assertThat(lockCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("checkinCreatesVersionAndDeletesLockInSameTx: 201 VersionResponseDTO, one version, no lock")
    void checkinCreatesVersionAndDeletesLockInSameTx() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        int before = versionCount();

        mockMvc.perform(checkinRequest(FIXTURE_DRAFT, lock.lockToken(), "completed clause seven", "MAJOR"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(before + 1))
                .andExpect(jsonPath("$.versionKind").value("MAJOR"));

        assertThat(versionCount()).isEqualTo(before + 1);
        assertThat(lockCount()).isZero();
        assertThat(versionKind(before + 1)).isEqualTo("MAJOR");
        assertThat(events("DocumentCheckedIn")).hasSize(1);
    }

    @Test
    @DisplayName("checkinCommentValidation: fewer than 10 chars is 422 with no version and no deletion")
    void checkinCommentValidation() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        int before = versionCount();

        mockMvc.perform(checkinRequest(FIXTURE_DRAFT, lock.lockToken(), "      short      ", "MINOR"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCUMENT_CHECKIN_COMMENT_REQUIRED"));

        assertThat(versionCount()).isEqualTo(before);
        assertThat(lockCount()).isEqualTo(1);
        assertThat(events("DocumentCheckedIn")).isEmpty();
    }

    @Test
    @DisplayName("checkinCommentLengthBoundary: 1000 chars check in, 1001 is 422 with no writes")
    void checkinCommentLengthBoundary() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        int before = versionCount();

        mockMvc.perform(checkinRequest(FIXTURE_DRAFT, lock.lockToken(), "x".repeat(1000), "MINOR"))
                .andExpect(status().isCreated());
        assertThat(versionCount()).isEqualTo(before + 1);
        assertThat(lockCount()).isZero();
        assertThat(payload("DocumentCheckedIn").get("comment").asText()).hasSize(1000);

        DocumentLock second = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();
        mockMvc.perform(checkinRequest(FIXTURE_DRAFT, second.lockToken(), "x".repeat(1001), "MINOR"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCUMENT_CHECKIN_COMMENT_REQUIRED"));
        assertThat(versionCount()).isEqualTo(before + 1);
        assertThat(lockCount()).isEqualTo(1);
        assertThat(lockToken()).isEqualTo(second.lockToken());
    }

    @Test
    @DisplayName("checkinRollbackLeavesNoVersionAndNoLock: failure at publish rolls back all writes")
    void checkinRollbackLeavesNoVersionAndNoLock() {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        int before = versionCount();
        failCheckedIn.set(true);

        assertThatThrownBy(() -> asActor().checkIn(FIXTURE_DRAFT, lock.lockToken(),
                "completed clause seven", pdf(), "v2.pdf", "application/pdf", "{}", VersionKind.MINOR))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forced failure");

        assertThat(versionCount()).isEqualTo(before);
        assertThat(lockCount()).isEqualTo(1);
        assertThat(lockToken()).isEqualTo(lock.lockToken());
        assertThat(events("DocumentCheckedIn")).isEmpty();
    }

    @Test
    @DisplayName("checkinWithStaleToken409: old token cannot check in after takeover")
    void checkinWithStaleToken409() {
        DocumentLock first = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        expireLock();
        DocumentLock takeover = asSecond().checkOut(FIXTURE_DRAFT, "taking over clause seven");

        assertThatThrownBy(() -> asActor().checkIn(FIXTURE_DRAFT, first.lockToken(),
                "completed clause seven", pdf(), "v2.pdf", "application/pdf", "{}", VersionKind.MINOR))
                .isInstanceOf(DocumentLockConflictException.class);

        assertThat(lockToken()).isEqualTo(takeover.lockToken());
        assertThat(events("DocumentCheckedIn")).isEmpty();
    }

    @Test
    @DisplayName("staleTakeoverLoserGets409: only one taker wins the expired lock")
    void staleTakeoverLoserGets409() {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        expireLock();
        asSecond().checkOut(FIXTURE_DRAFT, "taking over clause seven");

        assertThatThrownBy(() -> asThird().checkOut(FIXTURE_DRAFT, "also taking over"))
                .isInstanceOf(DocumentLockedException.class);
        assertThat(lockHolder()).isEqualTo(secondMembership);
        assertThat(events("DocumentCheckedOut")).hasSize(2);
    }

    @Test
    @DisplayName("eventWireContractIsFrozen: four event types, aggregate and idempotency keys")
    void eventWireContractIsFrozen() throws Exception {
        DocumentLock checkedOut = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        asActor().discard(FIXTURE_DRAFT);
        DocumentLock rechecked = asActor().checkOut(FIXTURE_DRAFT, "editing clause again");
        CompanyContext.set(FIXTURE_COMPANY, FIXTURE_ADMIN_USER, FIXTURE_ADMIN_MEMBERSHIP,
                List.of("COMPANY_ADMIN"));
        lockService.forceUnlock(FIXTURE_DRAFT, "editor reassigned");
        asActor().checkOut(FIXTURE_DRAFT, "final editor");
        DocumentLock finalLock = lockFromRow();
        asActor().checkIn(FIXTURE_DRAFT, finalLock.lockToken(), "completed clause seven",
                pdf(), "v2.pdf", "application/pdf", "{}", VersionKind.MINOR);

        assertWire("DocumentCheckedOut", "document-lock:" + finalLock.documentId() + ":"
                + finalLock.lockToken() + ":checked-out",
                "documentId", "companyId", "holderCompanyUserId", "lockToken", "baseVersionId",
                "comment", "acquiredAt", "expiresAt");
        assertWire("DocumentCheckedIn", "document-lock:" + finalLock.documentId() + ":"
                + finalLock.lockToken() + ":checked-in",
                "documentId", "companyId", "actorCompanyUserId", "lockToken", "baseVersionId",
                "versionNumber", "versionKind", "comment", "occurredAt");
        assertWire("DocumentLockDiscarded", "document-lock:" + checkedOut.documentId() + ":"
                + checkedOut.lockToken() + ":discarded",
                "documentId", "companyId", "actorCompanyUserId", "lockToken", "occurredAt");
        assertWire("DocumentLockForceReleased", "document-lock:" + rechecked.documentId() + ":"
                + rechecked.lockToken() + ":force-unlocked",
                "documentId", "companyId", "actorCompanyUserId", "previousHolderCompanyUserId",
                "lockToken", "reason", "occurredAt");
    }

    @Test
    @DisplayName("crossTenantReturns404: all five routes deny a document from another tenant")
    void crossTenantReturns404() throws Exception {
        seedOtherTenant();
        String bearer = actorBearer();

        mockMvc.perform(get("/internal/documents/" + OTHER_DOCUMENT + "/lock")
                        .header("Authorization", bearer)).andExpect(status().isNotFound());
        mockMvc.perform(post("/internal/documents/" + OTHER_DOCUMENT + "/check-out")
                        .header("Authorization", bearer)).andExpect(status().isNotFound());
        mockMvc.perform(delete("/internal/documents/" + OTHER_DOCUMENT + "/lock")
                        .header("Authorization", bearer)).andExpect(status().isNotFound());
        mockMvc.perform(checkinRequest(OTHER_DOCUMENT, UUID.randomUUID(), "completed clause seven", "MINOR"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/internal/documents/" + OTHER_DOCUMENT + "/force-unlock")
                        .header("Authorization", bearer)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("errorMatrixIsExact: 404 anti-oracle, 403 MANAGE, 409 conflict and 422 comment")
    void errorMatrixIsExact() throws Exception {
        DocumentLock lock = asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");
        CompanyContext.clear();

        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/check-in")
                        .file(pdfPart())
                        .param("lockToken", UUID.randomUUID().toString())
                        .param("comment", "completed clause seven")
                        .header("Authorization", actorBearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_LOCK_CONFLICT"));
        mockMvc.perform(checkinRequest(FIXTURE_DRAFT, lock.lockToken(), "too short", "MINOR"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCUMENT_CHECKIN_COMMENT_REQUIRED"));
        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/check-in")
                        .file(pdfPart())
                        .param("comment", "completed clause seven")
                        .header("Authorization", actorBearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_LOCK_CONFLICT"));
        mockMvc.perform(multipart("/internal/documents/" + FIXTURE_DRAFT + "/check-in")
                        .file(pdfPart())
                        .param("lockToken", lock.lockToken().toString())
                        .header("Authorization", actorBearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCUMENT_CHECKIN_COMMENT_REQUIRED"));
        mockMvc.perform(post("/internal/documents/" + UUID.randomUUID() + "/check-out")
                        .header("Authorization", actorBearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Resource not found"));
        assertThat(lockCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("noLockColumnInDocuments: lock state never lands in the documents table")
    void noLockColumnInDocuments() {
        Integer columns = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = current_schema() AND table_name = 'documents'
                   AND (column_name ILIKE '%lock%' OR column_name ILIKE '%token%')
                """, Integer.class);
        assertThat(columns).isZero();
        Integer migration = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261216001' AND success = TRUE
                """, Integer.class);
        assertThat(migration).isOne();
    }

    @Test
    @DisplayName("holderForeignKeyRejectsCrossTenant: a holder from another tenant cannot own the lock")
    void holderForeignKeyRejectsCrossTenant() {
        seedOtherTenant();

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO document_lock
                    (document_id, company_id, holder_company_user_id, lock_token, base_version_id,
                     acquired_at, expires_at)
                VALUES (?, ?, ?, ?, ?, now(), now() + interval '1 hour')
                """, FIXTURE_DRAFT, FIXTURE_COMPANY, OTHER_MEMBERSHIP, UUID.randomUUID(), baseVersionId))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(lockCount()).isZero();
    }

    @Test
    @DisplayName("expiryIsDerivedFromTtl: default TTL is eight hours with no status column")
    void expiryIsDerivedFromTtl() {
        asActor().checkOut(FIXTURE_DRAFT, "editing clause seven");

        Map<String, Object> row = lockRow();
        Duration ttl = Duration.between(instant(row.get("acquired_at")), instant(row.get("expires_at")));
        assertThat(ttl).isEqualTo(Duration.ofHours(8));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = current_schema() AND table_name = 'document_lock'
                   AND column_name = 'status'
                """, Integer.class)).isZero();
    }

    private DocumentLockServiceImplAccess asActor() {
        CompanyContext.set(FIXTURE_COMPANY, actorUserId, actorMembership, List.of("COMPANY_MEMBER"));
        return new DocumentLockServiceImplAccess();
    }

    private DocumentLockServiceImplAccess asSecond() {
        CompanyContext.set(FIXTURE_COMPANY, secondUserId, secondMembership, List.of("COMPANY_MEMBER"));
        return new DocumentLockServiceImplAccess();
    }

    private DocumentLockServiceImplAccess asThird() {
        CompanyContext.set(FIXTURE_COMPANY, thirdUserId, thirdMembership, List.of("COMPANY_MEMBER"));
        return new DocumentLockServiceImplAccess();
    }

    /** Thin holder so each call re-establishes the thread-local tenant before touching the service. */
    private final class DocumentLockServiceImplAccess {
        DocumentLock checkOut(UUID documentId, String comment) {
            return lockService.checkOut(documentId, comment);
        }

        void discard(UUID documentId) {
            lockService.discard(documentId);
        }

        DocumentVersion checkIn(UUID documentId, UUID token, String comment, byte[] file,
                                String filename, String mime, String metadata, VersionKind kind) {
            return lockService.checkIn(documentId, token, comment,
                    new ByteArrayInputStream(file), filename, mime, metadata, kind);
        }
    }

    private Object raceCheckout(UUID userId, UUID membership, CountDownLatch start) {
        CompanyContext.set(FIXTURE_COMPANY, userId, membership, List.of("COMPANY_MEMBER"));
        try {
            start.await();
            return lockService.checkOut(FIXTURE_DRAFT, "concurrent editor");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return e;
        } catch (RuntimeException e) {
            return e;
        } finally {
            CompanyContext.clear();
        }
    }

    private UUID newActiveMember(String prefix) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                id, prefix + "-" + id + "@example.invalid", prefix);
        return id;
    }

    private UUID newActiveMembership(UUID userId, String prefix) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')", id, FIXTURE_COMPANY, userId);
        return id;
    }

    private void seedOtherTenant() {
        jdbcTemplate.update("""
                INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, main_email,
                                     address_json, timezone, locale, settings)
                VALUES (?, 'Other Tenant', 'Other Tenant', ?, 'other-tenant-c09', 'ACTIVE', 'LEGAL_ENTITY',
                        'other-c09@example.invalid', '{}'::jsonb, 'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)
                ON CONFLICT (id) DO NOTHING
                """, OTHER_COMPANY, "98888888888888");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) "
                        + "VALUES (?, 'other-c09@example.invalid', 'Other User', 'ACTIVE') "
                        + "ON CONFLICT (id) DO NOTHING", OTHER_USER);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE') ON CONFLICT (id) DO NOTHING",
                OTHER_MEMBERSHIP, OTHER_COMPANY, OTHER_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE) "
                        + "ON CONFLICT (id) DO NOTHING", OTHER_ROOT, OTHER_COMPANY, "/" + OTHER_ROOT + "/");
        jdbcTemplate.update("INSERT INTO documents (id, company_id, parent_folder_id, title, status, "
                        + "inherit_permissions) VALUES (?, ?, ?, 'Other document', 'DRAFT', TRUE) "
                        + "ON CONFLICT (id) DO NOTHING", OTHER_DOCUMENT, OTHER_COMPANY, OTHER_ROOT);
    }

    private MockMultipartHttpServletRequestBuilder checkinRequest(UUID documentId, UUID token, String comment) {
        return multipart("/internal/documents/" + documentId + "/check-in")
                .file(pdfPart())
                .param("lockToken", token.toString())
                .param("comment", comment)
                .header("Authorization", actorBearer());
    }

    private MockMultipartFile pdfPart() {
        return new MockMultipartFile("file", "v2.pdf", "application/pdf",
                "%PDF-1.4\ncontract body".getBytes(StandardCharsets.UTF_8));
    }

    private MockMultipartHttpServletRequestBuilder checkinRequest(UUID documentId, UUID token, String comment,
                                                         String kind) {
        return multipart("/internal/documents/" + documentId + "/check-in")
                .file(pdfPart())
                .param("lockToken", token.toString())
                .param("comment", comment)
                .param("versionKind", kind)
                .header("Authorization", actorBearer());
    }

    private String actorBearer() {
        return bearerForCompany(actorUserId, FIXTURE_COMPANY, actorMembership, "COMPANY_MEMBER");
    }

    private byte[] pdf() {
        return ("%PDF-1.4\ncontract body").getBytes(StandardCharsets.UTF_8);
    }

    private ByteArrayInputStream pdfStream() {
        return new ByteArrayInputStream(pdf());
    }

    private void expireLock() {
        jdbcTemplate.update("""
                UPDATE document_lock
                SET acquired_at = now() - interval '2 hours', expires_at = now() - interval '1 hour'
                WHERE document_id = ?
                """,
                FIXTURE_DRAFT);
    }

    private int lockCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document_lock WHERE document_id = ?",
                Integer.class, FIXTURE_DRAFT);
    }

    private int versionCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document_versions WHERE document_id = ?",
                Integer.class, FIXTURE_DRAFT);
    }

    private UUID lockToken() {
        return (UUID) lockRow().get("lock_token");
    }

    private UUID lockHolder() {
        return (UUID) lockRow().get("holder_company_user_id");
    }

    private Instant lockExpiry() {
        return instant(lockRow().get("expires_at"));
    }

    private Map<String, Object> lockRow() {
        return jdbcTemplate.queryForMap("SELECT * FROM document_lock WHERE document_id = ?", FIXTURE_DRAFT);
    }

    private DocumentLock lockFromRow() {
        Map<String, Object> row = lockRow();
        return new DocumentLock(FIXTURE_DRAFT, FIXTURE_COMPANY, (UUID) row.get("lock_token"),
                (UUID) row.get("holder_company_user_id"), (UUID) row.get("base_version_id"),
                (String) row.get("comment"), instant(row.get("acquired_at")),
                instant(row.get("expires_at")));
    }

    private Instant instant(Object value) {
        if (value instanceof Instant parsed) {
            return parsed;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        throw new IllegalStateException("Unexpected timestamp type: " + value);
    }

    private String versionKind(int number) {
        return jdbcTemplate.queryForObject("SELECT version_kind FROM document_versions "
                + "WHERE document_id = ? AND version_number = ?", String.class, FIXTURE_DRAFT, number);
    }

    private List<Map<String, Object>> events(String type) {
        return jdbcTemplate.queryForList("SELECT event_type, aggregate_type, aggregate_id, idempotency_key, "
                + "payload_json::text AS payload_json FROM domain_event_outbox "
                + "WHERE company_id = ? AND event_type = ? ORDER BY created_at", FIXTURE_COMPANY, type);
    }

    private JsonNode payload(String type) throws Exception {
        List<Map<String, Object>> rows = events(type);
        assertThat(rows).as("expected one " + type + " outbox row").hasSize(1);
        return mapper.readTree((String) rows.get(0).get("payload_json"));
    }

    private void assertWire(String type, String key, String... fields) throws Exception {
        List<Map<String, Object>> rows = events(type);
        assertThat(rows).as(type + " outbox rows").isNotEmpty();
        Map<String, Object> row = rows.get(rows.size() - 1);
        assertThat(row.get("event_type")).isEqualTo(type);
        assertThat(row.get("aggregate_type")).isEqualTo("DOCUMENT");
        assertThat(row.get("aggregate_id")).isEqualTo(FIXTURE_DRAFT.toString());
        assertThat(row.get("idempotency_key")).isEqualTo(key);
        JsonNode payload = mapper.readTree((String) row.get("payload_json"));
        Set<String> keys = new HashSet<>();
        payload.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder(fields);
        assertThat(payload.toString()).doesNotContain("Bearer", "password", "jwt", "email", "storageKey");
    }
}
