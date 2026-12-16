package br.com.fusionlf.ecm.audit.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.exception.LegalHoldException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldPlaceCommand;
import br.com.fusionlf.ecm.audit.api.service.LegalHoldView;
import br.com.fusionlf.ecm.audit.impl.entity.LegalHoldEntity;
import br.com.fusionlf.ecm.audit.impl.repository.LegalHoldRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit gate for {@link LegalHoldServiceImpl} (RT-004, TDD-first per SPEC section 9):
 * the authorization matrix of section 3 (tenant admin / platform admin / foreign
 * tenant / tenant-wide / expiry) with mocked repository + recorder, real impl via
 * constructor and actor taken ONLY from {@link CompanyContext}. Audit trail is
 * asserted through the captured {@link AuditEventDraft}; the frozen SQL active
 * predicate (released_at IS NULL AND unexpired) lives in the DB/spike functions and
 * is only proven on the real path by LegalHoldIT (CA-03).
 */
@ExtendWith(MockitoExtension.class)
class LegalHoldServiceImplTest {

    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID FOREIGN_COMPANY_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID COMPANY_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID RESOURCE_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID DOCUMENT_TYPE_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID HOLD_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-18T10:15:30Z");
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private LegalHoldRepository repository;

    @Mock
    private AuditRecorder auditRecorder;

    private LegalHoldServiceImpl service() {
        Clock clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
        return new LegalHoldServiceImpl(repository, auditRecorder, clock);
    }

    private static void tenantAdmin() {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of("COMPANY_ADMIN"));
    }

    private static void platformAdmin() {
        CompanyContext.set(COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of("PLATFORM_ADMIN"));
    }

    private LegalHoldPlaceCommand resourceCommand() {
        return new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", NOW.plusDays(90));
    }

    private LegalHoldEntity savedHold() {
        LegalHoldEntity entity = new LegalHoldEntity();
        entity.setHoldId(HOLD_ID);
        entity.setCompanyId(COMPANY_ID);
        entity.setResourceType("DOCUMENT");
        entity.setResourceId(RESOURCE_ID);
        entity.setDocumentTypeId(null);
        entity.setReason("Litigation 42");
        entity.setPlacedBy(USER_ID);
        entity.setPlacedAt(NOW);
        entity.setExpiresAt(NOW.plusDays(90));
        return entity;
    }

    private LegalHoldEntity captureSaved() {
        ArgumentCaptor<LegalHoldEntity> captor = ArgumentCaptor.forClass(LegalHoldEntity.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private AuditEventDraft captureDraft() {
        ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    // --- place: success paths -------------------------------------------------

    @Test
    @DisplayName("place resource hold (tenant admin): row with actor/reason + LEGAL_HOLD_PLACED draft, same tx")
    void whenPlaceResourceByTenantAdmin_thenRowAndAuditRecorded() {
        tenantAdmin();
        when(repository.save(any(LegalHoldEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LegalHoldView view = service().place(resourceCommand());

        LegalHoldEntity row = captureSaved();
        assertThat(row.getHoldId()).isNotNull();
        assertThat(row.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(row.getResourceType()).isEqualTo("DOCUMENT");
        assertThat(row.getResourceId()).isEqualTo(RESOURCE_ID);
        assertThat(row.getDocumentTypeId()).isNull();
        assertThat(row.getReason()).isEqualTo("Litigation 42");
        assertThat(row.getPlacedBy()).isEqualTo(USER_ID);
        assertThat(row.getPlacedAt()).isEqualTo(NOW);
        assertThat(row.getExpiresAt()).isEqualTo(NOW.plusDays(90));
        assertThat(row.getReleasedAt()).isNull();
        assertThat(row.getReleasedBy()).isNull();

        assertThat(view.holdId()).isEqualTo(row.getHoldId());
        assertThat(view.companyId()).isEqualTo(COMPANY_ID);
        assertThat(view.resourceType()).isEqualTo("DOCUMENT");
        assertThat(view.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(view.documentTypeId()).isNull();
        assertThat(view.reason()).isEqualTo("Litigation 42");
        assertThat(view.placedBy()).isEqualTo(USER_ID);
        assertThat(view.placedAt()).isEqualTo(NOW);
        assertThat(view.expiresAt()).isEqualTo(NOW.plusDays(90));
        assertThat(view.releasedAt()).isNull();
        assertThat(view.releasedBy()).isNull();

        AuditEventDraft draft = captureDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.LEGAL_HOLD_PLACED);
        assertThat(draft.resourceType()).isEqualTo("LEGAL_HOLD");
        assertThat(draft.resourceId()).isEqualTo(row.getHoldId());
        assertThat(draft.outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(draft.companyId()).isEqualTo(COMPANY_ID);
        assertThat(draft.details()).contains("\"resourceType\":\"DOCUMENT\"");
        assertThat(draft.details()).contains(RESOURCE_ID.toString());
        assertThat(draft.details()).doesNotContain("Litigation");
    }

    @Test
    @DisplayName("place type hold (tenant admin): document_type_id recorded, resource targets null")
    void whenPlaceTypeByTenantAdmin_thenRowAndAuditRecorded() {
        tenantAdmin();
        when(repository.save(any(LegalHoldEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LegalHoldView view = service().place(new LegalHoldPlaceCommand(
                null, null, null, DOCUMENT_TYPE_ID, "Tax audit 2026", null));

        LegalHoldEntity row = captureSaved();
        assertThat(row.getResourceType()).isNull();
        assertThat(row.getResourceId()).isNull();
        assertThat(row.getDocumentTypeId()).isEqualTo(DOCUMENT_TYPE_ID);
        assertThat(view.documentTypeId()).isEqualTo(DOCUMENT_TYPE_ID);
        assertThat(view.expiresAt()).isNull();
        assertThat(captureDraft().action()).isEqualTo(AuditAction.LEGAL_HOLD_PLACED);
    }

    @Test
    @DisplayName("place tenant-wide by PLATFORM_ADMIN: accepted (3 targets null)")
    void whenPlaceTenantWideByPlatformAdmin_thenRowAndAuditRecorded() {
        platformAdmin();
        when(repository.save(any(LegalHoldEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LegalHoldView view = service().place(new LegalHoldPlaceCommand(
                null, null, null, null, "Court order 123", null));

        LegalHoldEntity row = captureSaved();
        assertThat(row.getResourceType()).isNull();
        assertThat(row.getResourceId()).isNull();
        assertThat(row.getDocumentTypeId()).isNull();
        assertThat(row.getCompanyId()).isEqualTo(COMPANY_ID);
        assertThat(view.companyId()).isEqualTo(COMPANY_ID);
        assertThat(captureDraft().details()).contains("\"tenantWide\":true");
    }

    @Test
    @DisplayName("place by PLATFORM_ADMIN with explicit foreign companyId: targets that tenant")
    void whenPlaceByPlatformAdminWithExplicitCompany_thenTargetsThatCompany() {
        platformAdmin();
        when(repository.save(any(LegalHoldEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LegalHoldView view = service().place(new LegalHoldPlaceCommand(
                FOREIGN_COMPANY_ID, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", null));

        assertThat(captureSaved().getCompanyId()).isEqualTo(FOREIGN_COMPANY_ID);
        assertThat(view.companyId()).isEqualTo(FOREIGN_COMPANY_ID);
        assertThat(captureDraft().companyId()).isEqualTo(FOREIGN_COMPANY_ID);
    }

    // --- place: rejection paths (zero writes) ---------------------------------

    @Test
    @DisplayName("place tenant-wide by COMPANY_ADMIN: 403 TENANT_WIDE_REQUIRES_PLATFORM_ADMIN, zero writes")
    void whenPlaceTenantWideByTenantAdmin_thenForbiddenAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, null, null, null, "Court order 123", null)))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.TENANT_WIDE_REQUIRES_PLATFORM_ADMIN);
                    assertThat(((LegalHoldException) error).getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place for foreign company by non-platform: 404 CROSS_TENANT, zero writes")
    void whenPlaceForeignByTenantAdmin_thenNotFoundAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                FOREIGN_COMPANY_ID, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", null)))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.CROSS_TENANT);
                    assertThat(((LegalHoldException) error).getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                });
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place without company in context for non-platform: 404 CROSS_TENANT, zero writes")
    void whenPlaceWithoutContextCompany_thenNotFoundAndNoWrites() {
        CompanyContext.set(null, USER_ID, COMPANY_USER_ID, List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service().place(resourceCommand()))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> assertThat(((LegalHoldException) error).getReason())
                        .isEqualTo(LegalHoldException.Reason.CROSS_TENANT));
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with platform admin but no company anywhere: 422 EXPIRES_AT_NOT_FUTURE-free domain rejection, zero writes")
    void whenPlaceByPlatformAdminWithoutAnyCompany_thenRejectedAndNoWrites() {
        CompanyContext.set(null, USER_ID, COMPANY_USER_ID, List.of("PLATFORM_ADMIN"));

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", null)))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with blank reason: rejected, zero writes (null, empty and whitespace)")
    void whenPlaceWithBlankReason_thenRejectedAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, null, null)))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "", null)))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "   ", null)))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with expires_at not in the future: 422 EXPIRES_AT_NOT_FUTURE, zero writes")
    void whenPlaceWithPastExpiry_thenUnprocessableAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", NOW.minusSeconds(1))))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.EXPIRES_AT_NOT_FUTURE);
                    assertThat(((LegalHoldException) error).getHttpStatus())
                            .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                });
        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", RESOURCE_ID, null, "Litigation 42", NOW)))
                .isInstanceOf(LegalHoldException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with resource_type but no resource_id: rejected, zero writes")
    void whenPlaceWithResourceTypeOnly_thenRejectedAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "DOCUMENT", null, null, "Litigation 42", null)))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with resource_id but no resource_type: rejected, zero writes")
    void whenPlaceWithResourceIdOnly_thenRejectedAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, null, RESOURCE_ID, null, "Litigation 42", null)))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place with malformed resource_type: rejected before any write, zero writes")
    void whenPlaceWithMalformedResourceType_thenRejectedAndNoWrites() {
        tenantAdmin();

        assertThatThrownBy(() -> service().place(new LegalHoldPlaceCommand(
                null, "document", RESOURCE_ID, null, "Litigation 42", null)))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("place without actor in context: rejected, never fabricated, zero writes")
    void whenPlaceWithoutActor_thenRejectedAndNoWrites() {
        CompanyContext.set(COMPANY_ID, null, null, List.of("COMPANY_ADMIN"));

        assertThatThrownBy(() -> service().place(resourceCommand()))
                .isInstanceOf(DomainException.class);
        verify(repository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    // --- release ---------------------------------------------------------------

    @Test
    @DisplayName("release own hold (tenant admin): released_at/released_by set + LEGAL_HOLD_RELEASED draft")
    void whenReleaseOwnHoldByTenantAdmin_thenReleasedAndAuditRecorded() {
        tenantAdmin();
        LegalHoldEntity existing = savedHold();
        when(repository.findById(HOLD_ID)).thenReturn(Optional.of(existing));
        when(repository.update(existing)).thenReturn(existing);

        LegalHoldView view = service().release(HOLD_ID);

        verify(repository).update(existing);
        assertThat(existing.getReleasedAt()).isEqualTo(NOW);
        assertThat(existing.getReleasedBy()).isEqualTo(USER_ID);
        assertThat(view.releasedAt()).isEqualTo(NOW);
        assertThat(view.releasedBy()).isEqualTo(USER_ID);
        assertThat(view.holdId()).isEqualTo(HOLD_ID);

        AuditEventDraft draft = captureDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.LEGAL_HOLD_RELEASED);
        assertThat(draft.resourceType()).isEqualTo("LEGAL_HOLD");
        assertThat(draft.resourceId()).isEqualTo(HOLD_ID);
        assertThat(draft.outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(draft.companyId()).isEqualTo(COMPANY_ID);
    }

    @Test
    @DisplayName("release of nonexistent hold: 404 CROSS_TENANT anti-oracle, zero writes")
    void whenReleaseNonexistent_thenNotFoundAndNoWrites() {
        tenantAdmin();
        when(repository.findById(HOLD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().release(HOLD_ID))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.CROSS_TENANT);
                    assertThat(((LegalHoldException) error).getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                });
        verify(repository, never()).update(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("release of foreign tenant hold by non-platform: 404 CROSS_TENANT, zero writes")
    void whenReleaseForeignHoldByTenantAdmin_thenNotFoundAndNoWrites() {
        tenantAdmin();
        LegalHoldEntity foreign = savedHold();
        foreign.setCompanyId(FOREIGN_COMPANY_ID);
        when(repository.findById(HOLD_ID)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service().release(HOLD_ID))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> assertThat(((LegalHoldException) error).getReason())
                        .isEqualTo(LegalHoldException.Reason.CROSS_TENANT));
        assertThat(foreign.getReleasedAt()).isNull();
        verify(repository, never()).update(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("release tenant-wide hold by COMPANY_ADMIN: 403, zero writes")
    void whenReleaseTenantWideByTenantAdmin_thenForbiddenAndNoWrites() {
        tenantAdmin();
        LegalHoldEntity wide = savedHold();
        wide.setResourceType(null);
        wide.setResourceId(null);
        wide.setDocumentTypeId(null);
        when(repository.findById(HOLD_ID)).thenReturn(Optional.of(wide));

        assertThatThrownBy(() -> service().release(HOLD_ID))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.TENANT_WIDE_REQUIRES_PLATFORM_ADMIN);
                    assertThat(((LegalHoldException) error).getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                });
        verify(repository, never()).update(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("release of already-released hold: 409 ALREADY_RELEASED, zero writes")
    void whenReleaseAlreadyReleased_thenConflictAndNoWrites() {
        tenantAdmin();
        LegalHoldEntity released = savedHold();
        released.setReleasedAt(NOW.minusDays(1));
        released.setReleasedBy(USER_ID);
        when(repository.findById(HOLD_ID)).thenReturn(Optional.of(released));

        assertThatThrownBy(() -> service().release(HOLD_ID))
                .isInstanceOf(LegalHoldException.class)
                .satisfies(error -> {
                    assertThat(((LegalHoldException) error).getReason())
                            .isEqualTo(LegalHoldException.Reason.ALREADY_RELEASED);
                    assertThat(((LegalHoldException) error).getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                });
        verify(repository, never()).update(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    @DisplayName("release by PLATFORM_ADMIN in foreign tenant context: allowed for any hold of that tenant")
    void whenReleaseByPlatformAdmin_thenAllowedAcrossTenants() {
        CompanyContext.set(FOREIGN_COMPANY_ID, USER_ID, COMPANY_USER_ID, List.of("PLATFORM_ADMIN"));
        LegalHoldEntity existing = savedHold();
        existing.setCompanyId(FOREIGN_COMPANY_ID);
        when(repository.findById(HOLD_ID)).thenReturn(Optional.of(existing));
        when(repository.update(existing)).thenReturn(existing);

        LegalHoldView view = service().release(HOLD_ID);

        assertThat(view.companyId()).isEqualTo(FOREIGN_COMPANY_ID);
        assertThat(existing.getReleasedBy()).isEqualTo(USER_ID);
        assertThat(captureDraft().companyId()).isEqualTo(FOREIGN_COMPANY_ID);
    }
}
