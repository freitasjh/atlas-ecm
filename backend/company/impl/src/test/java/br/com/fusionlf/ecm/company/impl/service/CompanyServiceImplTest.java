package br.com.fusionlf.ecm.company.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.exception.AuditUnavailableException;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.exception.CompanyImmutableFieldException;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import br.com.fusionlf.ecm.company.fake.CompanyFake;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import br.com.fusionlf.ecm.company.impl.repository.CompanyRepository;
import br.com.fusionlf.ecm.company.impl.specification.CompanySpecification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CompanyServiceImplTest {

    @Mock
    private CompanyRepository repository;

    @Mock
    private CompanyCreateRateLimiter rateLimiter;

    @Mock
    private TenantRootProvisioner rootProvisioner;

    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private CompanyServiceImpl service;

    /**
     * acl-global-row-scope (I-3): the service now answers a GLOBAL row only to a caller whose
     * scope says so, so a test that exercises a happy path has to say who the caller is. The
     * default here is the platform, which is the operator of a global row; the tests that are
     * ABOUT the scope set their own tenant and assert the refusal.
     */
    private static final UUID PLATFORM_SCOPE = UUID.fromString("a6000000-0000-4000-8000-000000000001");

    @BeforeEach
    void setUp() {
        CompanyContext.clear();
        CompanyContext.set(null, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
    }

    /** A tenant administrator whose own tenant is `tenantId`. */
    private void callerIsAdminOf(UUID tenantId) {
        CompanyContext.set(tenantId, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
    }

    @AfterEach
    void tearDown() {
        CompanyContext.clear();
    }

    @Test
    void whenCreate_thenReturnSuccess_withAutoSlug() {
        Company input = CompanyFake.fakeWithoutSlug();
        input.setSlug(null);
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        savedEntity.setSlug("acme-corp");

        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(any());
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        Company result = service.create(input);

        assertThat(result).isNotNull();
        assertThat(result.getSlug()).isEqualTo("acme-corp");
        assertThat(result.getDocument().value()).isEqualTo("52998224725");
        assertThat(result.getStatus()).isEqualTo(CompanyStatus.PENDING_APPROVAL);

        ArgumentCaptor<CompanyEntity> captor = ArgumentCaptor.forClass(CompanyEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getSlug()).isEqualTo("acme-corp");
        verify(rateLimiter).checkAllowed(any(), any());
    }

    @Test
    void whenCreate_thenReturnSuccess_withExplicitSlugUnique() {
        Company input = CompanyFake.fake();
        input.setSlug("my-company");
        input.setWebsite("https://example.com");
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        savedEntity.setSlug("my-company");

        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(eq("my-company"));
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        Company result = service.create(input);

        assertThat(result.getSlug()).isEqualTo("my-company");
        verify(repository).save(any(CompanyEntity.class));
    }

    @Test
    void whenCreate_thenGenerateUniqueSlug_whenSlugAlreadyExists() {
        Company input = CompanyFake.fake();
        input.setSlug("acme-corp");
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        savedEntity.setSlug("acme-corp-2");

        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(true).when(repository).existsBySlug(eq("acme-corp"));
        doReturn(false).when(repository).existsBySlug(eq("acme-corp-2"));
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        Company result = service.create(input);

        assertThat(result.getSlug()).isEqualTo("acme-corp-2");
        ArgumentCaptor<CompanyEntity> captor = ArgumentCaptor.forClass(CompanyEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getSlug()).isEqualTo("acme-corp-2");
    }

    @Test
    void whenCreate_thenThrowDocumentAlreadyExists() {
        Company input = CompanyFake.fake();
        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(true).when(repository).existsByDocument(eq("52998224725"));

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(CompanyAlreadyExistsException.class)
                .hasMessageContaining("document");

        verify(repository, never()).save(any());
    }

    @Test
    void whenCreate_thenThrowWhenDocumentNull() {
        Company input = CompanyFake.fakeWithoutDocument();
        doNothing().when(rateLimiter).checkAllowed(any(), any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Document is required");
    }

    @Test
    void whenCreate_thenThrowWebsitePrivateIp() {
        Company input = CompanyFake.fake();
        input.setWebsite("https://192.168.1.10/path");
        doNothing().when(rateLimiter).checkAllowed(any(), any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("private");

        verify(repository, never()).save(any());
    }

    @Test
    void whenCreate_thenThrowWebsiteLoopback() {
        Company input = CompanyFake.fake();
        input.setWebsite("https://127.0.0.1");
        doNothing().when(rateLimiter).checkAllowed(any(), any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(BaseException.class);
    }

    @Test
    void whenCreate_thenThrowWebsiteWithoutHttps() {
        Company input = CompanyFake.fake();
        input.setWebsite("http://example.com");
        doNothing().when(rateLimiter).checkAllowed(any(), any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("https://");
    }

    @Test
    void whenCreate_thenThrowWhenRepositoryFails() {
        Company input = CompanyFake.fakeWithoutSlug();
        input.setSlug(null);
        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(any());
        doThrow(new RuntimeException("DB error")).when(repository).save(any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("Error creating company");
    }

    @Test
    void whenFindById_thenReturnSuccess() {
        UUID id = UUID.randomUUID();
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setId(id);
        doReturn(Optional.of(entity)).when(repository).findById(eq(id));

        Company result = service.findById(id);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(id);
    }

    @Test
    void whenFindById_thenThrowNotFound() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findById(eq(id));

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    void whenFindById_thenRefusedOutOfScope_crossTenant() {
        UUID current = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        callerIsAdminOf(current);

        assertThatThrownBy(() -> service.findById(other))
                .as("the refusal is the ABSENT answer, not 403: a 403 next to a 404 is an oracle")
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessageNotContaining(other.toString());
        verify(repository, never()).findById(eq(other));
    }

    @Test
    void whenUpdate_thenThrowImmutableSlug() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake();
        input.setId(id);
        input.setSlug("different-slug");
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(id);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");

        doReturn(Optional.of(existing)).when(repository).findById(eq(id));

        assertThatThrownBy(() -> service.update(input))
                .isInstanceOf(CompanyImmutableFieldException.class)
                .hasMessageContaining("Slug is immutable");
    }

    @Test
    void whenUpdate_thenThrowImmutableDocument() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake();
        input.setId(id);
        input.setSlug("acme-corp");
        input.setDocument(br.com.fusionlf.ecm.commons.api.vo.Document.of("11144477735"));
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(id);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");

        doReturn(Optional.of(existing)).when(repository).findById(eq(id));

        assertThatThrownBy(() -> service.update(input))
                .isInstanceOf(CompanyImmutableFieldException.class)
                .hasMessageContaining("Document is immutable");
    }

    @Test
    void whenUpdate_thenReturnSuccess() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake();
        input.setId(id);
        input.setSlug("acme-corp");
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(id);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(id);
        updated.setSlug("acme-corp");

        doReturn(Optional.of(existing)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        Company result = service.update(input);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(id);
        verify(repository).update(any(CompanyEntity.class));
    }

    /**
     * NOT part of bug {@code acl-seed-tenant-no-root} — split out of the case that used to assert
     * status and type together. The behaviour itself is kept (it is required by
     * {@code company.status NOT NULL}: a PATCH from {@code CompanyFormView} that omits status would
     * otherwise write null), but it belongs to its own finding, documented as such in the bug doc.
     */
    @Test
    void whenUpdate_withoutStatus_thenPreserveExistingStatus() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake();
        input.setId(id);
        input.setSlug("acme-corp");
        input.setStatus(null);
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(id);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");
        existing.setStatus(CompanyStatus.ACTIVE);
        existing.setType(br.com.fusionlf.ecm.company.api.domain.CompanyType.LEGAL_ENTITY);
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(id);
        updated.setSlug("acme-corp");

        doReturn(Optional.of(existing)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        service.update(input);

        ArgumentCaptor<CompanyEntity> captor = ArgumentCaptor.forClass(CompanyEntity.class);
        verify(repository).update(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(CompanyStatus.ACTIVE);
    }

    @Test
    void whenUpdate_withoutType_thenPreserveExistingType() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake();
        input.setId(id);
        input.setSlug("acme-corp");
        input.setType(null);
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(id);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");
        existing.setStatus(CompanyStatus.ACTIVE);
        existing.setType(br.com.fusionlf.ecm.company.api.domain.CompanyType.LEGAL_ENTITY);
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(id);
        updated.setSlug("acme-corp");

        doReturn(Optional.of(existing)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        service.update(input);

        ArgumentCaptor<CompanyEntity> captor = ArgumentCaptor.forClass(CompanyEntity.class);
        verify(repository).update(captor.capture());
        assertThat(captor.getValue().getType())
                .isEqualTo(br.com.fusionlf.ecm.company.api.domain.CompanyType.LEGAL_ENTITY);
    }

    @Test
    void whenPatchStatus_thenReturnSuspended() {
        UUID id = UUID.randomUUID();
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setId(id);
        entity.setStatus(CompanyStatus.ACTIVE);
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(id);
        updated.setStatus(CompanyStatus.SUSPENDED);

        doReturn(Optional.of(entity)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        Company result = service.patchStatus(id, CompanyStatus.SUSPENDED, "policy violation");

        assertThat(result.getStatus()).isEqualTo(CompanyStatus.SUSPENDED);
        ArgumentCaptor<CompanyEntity> captor = ArgumentCaptor.forClass(CompanyEntity.class);
        verify(repository).update(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(CompanyStatus.SUSPENDED);
    }

    @Test
    void whenPatchStatus_thenThrowNotFound() {
        UUID id = UUID.randomUUID();
        doReturn(Optional.empty()).when(repository).findById(eq(id));

        assertThatThrownBy(() -> service.patchStatus(id, CompanyStatus.SUSPENDED, "reason"))
                .isInstanceOf(ObjectNotFoundException.class);
    }

    @Test
    void whenPatchStatus_thenThrowWhenStatusNull() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.patchStatus(id, null, "reason"))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Status is required");
    }

    @Test
    void whenFindAll_thenReturnPaged() {
        Pageable pageable = PageRequest.of(0, 20);
        CompanyEntity entity = CompanyFake.fakeEntity();
        Page<CompanyEntity> page = new PageImpl<>(List.of(entity), pageable, 1);
        doReturn(page).when(repository).findAll(any(Pageable.class));

        Page<Company> result = service.findAll(pageable);

        assertThat(result).isNotNull();
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getSlug()).isEqualTo("acme-corp");
    }

    @Test
    void whenFindAllWithFilter_thenReturnPaged() {
        Pageable pageable = PageRequest.of(0, 20);
        CompanyFilter filter = new CompanyFilter();
        filter.setName("Acme");
        CompanyEntity entity = CompanyFake.fakeEntity();
        Page<CompanyEntity> page = new PageImpl<>(List.of(entity), pageable, 1);
        doReturn(page).when(repository).findAll(any(Specification.class), eq(pageable));

        Page<Company> result = service.findAll(filter, pageable);

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(repository).findAll(any(Specification.class), eq(pageable));
    }

    @Test
    void whenFindAll_thenReturnList() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        doReturn(List.of(entity)).when(repository).findAll();

        List<Company> result = service.findAll();

        assertThat(result).hasSize(1);
    }

    @Test
    void whenDelete_thenThrowIllegalArgument() {
        Company input = CompanyFake.fake();

        assertThatThrownBy(() -> service.delete(input))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be deleted");
    }

    @Test
    void whenFindBySlug_thenReturnSuccess() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setSlug("acme-corp");
        doReturn(Optional.of(entity)).when(repository).findBySlug(eq("acme-corp"));

        Company result = service.findBySlug("acme-corp");

        assertThat(result.getSlug()).isEqualTo("acme-corp");
    }

    @Test
    void whenFindByDocument_thenReturnSuccess() {
        CompanyEntity entity = CompanyFake.fakeEntity();
        doReturn(Optional.of(entity)).when(repository).findByDocument(eq("52998224725"));

        Company result = service.findByDocument("529.982.247-25");

        assertThat(result).isNotNull();
        verify(repository).findByDocument(eq("52998224725"));
    }

    @Test
    void whenCreate_thenThrowRateLimitExceeded() {
        Company input = CompanyFake.fake();
        doThrow(new BaseException("Rate limit exceeded", org.springframework.http.HttpStatus.TOO_MANY_REQUESTS))
                .when(rateLimiter).checkAllowed(any(), any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("Rate limit");
    }

    @Test
    void whenFindById_asPlatformAdmin_thenReturnSuccess_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        CompanyContext.set(ownCompany, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setId(target);
        doReturn(Optional.of(entity)).when(repository).findById(eq(target));

        Company result = service.findById(target);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(target);
    }

    @Test
    void whenFindById_asTenant_thenRefusedOutOfScope_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        callerIsAdminOf(ownCompany);

        assertThatThrownBy(() -> service.findById(target))
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessageNotContaining(target.toString());
        verify(repository, never()).findById(any());
    }

    @Test
    void whenUpdate_asPlatformAdmin_thenReturnSuccess_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        CompanyContext.set(ownCompany, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        Company input = CompanyFake.fake();
        input.setId(target);
        input.setSlug("acme-corp");
        CompanyEntity existing = CompanyFake.fakeEntity();
        existing.setId(target);
        existing.setSlug("acme-corp");
        existing.setDocument("52998224725");
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(target);
        updated.setSlug("acme-corp");
        doReturn(Optional.of(existing)).when(repository).findById(eq(target));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        Company result = service.update(input);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(target);
    }

    @Test
    void whenUpdate_asTenant_thenRefusedOutOfScope_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        callerIsAdminOf(ownCompany);
        Company input = CompanyFake.fake();
        input.setId(target);

        assertThatThrownBy(() -> service.update(input))
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessageNotContaining(target.toString());
        verify(repository, never()).findById(any());
    }

    @Test
    void whenPatchStatus_asPlatformAdmin_thenReturnSuccess_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        CompanyContext.set(ownCompany, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setId(target);
        entity.setStatus(CompanyStatus.ACTIVE);
        CompanyEntity updated = CompanyFake.fakeEntity();
        updated.setId(target);
        updated.setStatus(CompanyStatus.SUSPENDED);
        doReturn(Optional.of(entity)).when(repository).findById(eq(target));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        Company result = service.patchStatus(target, CompanyStatus.SUSPENDED, "policy violation");

        assertThat(result.getStatus()).isEqualTo(CompanyStatus.SUSPENDED);
    }

    @Test
    void whenPatchStatus_asTenant_thenRefusedOutOfScope_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        callerIsAdminOf(ownCompany);

        assertThatThrownBy(() -> service.patchStatus(target, CompanyStatus.SUSPENDED, "reason"))
                .isInstanceOf(ObjectNotFoundException.class)
                .hasMessageNotContaining(target.toString());
        verify(repository, never()).findById(any());
    }

    @Test
    void whenFindBySlug_asPlatformAdmin_thenReturnSuccess_crossTenant() {
        UUID ownCompany = UUID.randomUUID();
        CompanyContext.set(ownCompany, UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        CompanyEntity entity = CompanyFake.fakeEntity();
        entity.setId(UUID.randomUUID());
        entity.setSlug("other-corp");
        doReturn(Optional.of(entity)).when(repository).findBySlug(eq("other-corp"));

        Company result = service.findBySlug("other-corp");

        assertThat(result.getSlug()).isEqualTo("other-corp");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void whenFindAllWithFilter_asTenant_thenScopedToOwnCompany() {
        UUID ownCompany = UUID.randomUUID();
        CompanyContext.set(ownCompany, UUID.randomUUID(), List.of("COMPANY_ADMIN"));
        Pageable pageable = PageRequest.of(0, 20);
        Page<CompanyEntity> page = new PageImpl<>(List.of(), pageable, 0);
        ArgumentCaptor<Specification<CompanyEntity>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        doReturn(page).when(repository).findAll(specCaptor.capture(), eq(pageable));

        service.findAll(new CompanyFilter(), pageable);

        Specification<CompanyEntity> spec = specCaptor.getValue();
        assertThat(spec).isNotNull();
        Root<CompanyEntity> root = org.mockito.Mockito.mock(Root.class);
        CriteriaQuery<?> query = org.mockito.Mockito.mock(CriteriaQuery.class);
        CriteriaBuilder cb = org.mockito.Mockito.mock(CriteriaBuilder.class);
        Path<Object> slugPath = org.mockito.Mockito.mock(Path.class);
        doReturn(slugPath).when(root).get("slug");
        Predicate internalPredicate = org.mockito.Mockito.mock(Predicate.class);
        doReturn(internalPredicate).when(cb).notEqual(slugPath, CompanySpecification.INTERNAL_PLATFORM_SLUG);
        Path<Object> idPath = org.mockito.Mockito.mock(Path.class);
        doReturn(idPath).when(root).get("id");
        doReturn(List.of(org.mockito.Mockito.mock(Order.class))).when(query).getOrderList();
        Predicate tenantPredicate = org.mockito.Mockito.mock(Predicate.class);
        doReturn(tenantPredicate).when(cb).equal(idPath, ownCompany);

        spec.toPredicate(root, query, cb);

        verify(cb).notEqual(slugPath, CompanySpecification.INTERNAL_PLATFORM_SLUG);
        verify(cb).equal(idPath, ownCompany);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void whenFindAllWithFilter_asPlatformAdmin_thenUnscoped() {
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        Pageable pageable = PageRequest.of(0, 20);
        Page<CompanyEntity> page = new PageImpl<>(List.of(), pageable, 0);
        ArgumentCaptor<Specification<CompanyEntity>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        doReturn(page).when(repository).findAll(specCaptor.capture(), eq(pageable));

        service.findAll(new CompanyFilter(), pageable);

        Specification<CompanyEntity> spec = specCaptor.getValue();
        assertThat(spec).isNotNull();
        Root<CompanyEntity> root = org.mockito.Mockito.mock(Root.class);
        CriteriaQuery<?> query = org.mockito.Mockito.mock(CriteriaQuery.class);
        CriteriaBuilder cb = org.mockito.Mockito.mock(CriteriaBuilder.class);
        doReturn(List.of(org.mockito.Mockito.mock(Order.class))).when(query).getOrderList();
        Path<Object> slugPath = org.mockito.Mockito.mock(Path.class);
        doReturn(slugPath).when(root).get("slug");
        Predicate internalPredicate = org.mockito.Mockito.mock(Predicate.class);
        doReturn(internalPredicate).when(cb).notEqual(slugPath, CompanySpecification.INTERNAL_PLATFORM_SLUG);

        spec.toPredicate(root, query, cb);

        verify(cb, never()).equal(any(), any());
        verify(cb).notEqual(slugPath, CompanySpecification.INTERNAL_PLATFORM_SLUG);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void whenFindAllWithFilter_includeInternal_thenNoExclusion() {
        CompanyContext.set(UUID.randomUUID(), UUID.randomUUID(), List.of("PLATFORM_ADMIN"));
        Pageable pageable = PageRequest.of(0, 20);
        Page<CompanyEntity> page = new PageImpl<>(List.of(), pageable, 0);
        ArgumentCaptor<Specification<CompanyEntity>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        doReturn(page).when(repository).findAll(specCaptor.capture(), eq(pageable));

        CompanyFilter filter = new CompanyFilter();
        filter.setIncludeInternal(true);
        service.findAll(filter, pageable);

        Specification<CompanyEntity> spec = specCaptor.getValue();
        assertThat(spec).isNotNull();
        Root<CompanyEntity> root = org.mockito.Mockito.mock(Root.class);
        CriteriaQuery<?> query = org.mockito.Mockito.mock(CriteriaQuery.class);
        CriteriaBuilder cb = org.mockito.Mockito.mock(CriteriaBuilder.class);
        doReturn(List.of(org.mockito.Mockito.mock(Order.class))).when(query).getOrderList();

        spec.toPredicate(root, query, cb);

        verify(cb, never()).notEqual(any(), any());
    }
    // ── BE-04 (bug acl-seed-tenant-no-root): tenant creation must provision the root ──

    @Test
    void whenCreate_thenProvisionTenantRootForPersistedCompany() {
        Company input = CompanyFake.fake();
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        savedEntity.setId(UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001"));

        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(any());
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        service.create(input);

        verify(rootProvisioner).provisionRoot(UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001"));
    }

    @Test
    void whenCreate_thenProvisionRootBeforeReturningAndAfterSaving() {
        Company input = CompanyFake.fake();
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        service.create(input);

        InOrder inOrder = inOrder(repository, rootProvisioner);
        inOrder.verify(repository).save(any(CompanyEntity.class));
        inOrder.verify(rootProvisioner).provisionRoot(savedEntity.getId());
    }

    @Test
    void whenCreate_thenPropagateRootProvisioningFailure() {
        Company input = CompanyFake.fake();
        CompanyEntity savedEntity = CompanyFake.fakeEntity();
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));
        doThrow(new DomainException("Tenant root provisioning failed"))
                .when(rootProvisioner).provisionRoot(any());

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("provisioning failed");

        verify(repository).save(any(CompanyEntity.class));
    }

    @Test
    void whenCreateRejected_thenNeverProvisionRoot() {
        Company input = CompanyFake.fake();
        doReturn(true).when(repository).existsByDocument(eq("52998224725"));

        assertThatThrownBy(() -> service.create(input))
                .isInstanceOf(CompanyAlreadyExistsException.class);

        verify(rootProvisioner, never()).provisionRoot(any());
    }

    // COV-007 company audit: override only when creating without a valid context.

    private AuditEventDraft capturedCompanyDraft() {
        ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        return captor.getValue();
    }

    @Test
    void whenCreatePlatformAudit_thenRecordsCreatedWithResultCompany() {
        // platform scope (null company in context): the override is the persisted result id
        Company input = CompanyFake.fake(); input.setSlug("my-company"); input.setWebsite("https://example.com");
        CompanyEntity savedEntity = CompanyFake.fakeEntity(); savedEntity.setSlug("my-company");
        UUID savedId = savedEntity.getId();
        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(any());
        doReturn(savedEntity).when(repository).save(any(CompanyEntity.class));

        service.create(input);

        AuditEventDraft draft = capturedCompanyDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_CREATED);
        assertThat(draft.resourceType()).isEqualTo("COMPANY");
        assertThat(draft.resourceId()).isEqualTo(savedId);
        assertThat(draft.companyId()).isEqualTo(savedId);
    }

    @Test
    void whenUpdateAudit_thenRecordsUpdatedOnce() {
        UUID id = UUID.randomUUID();
        Company input = CompanyFake.fake(); input.setId(id); input.setSlug("acme-corp");
        CompanyEntity existing = CompanyFake.fakeEntity(); existing.setId(id); existing.setSlug("acme-corp"); existing.setDocument("52998224725");
        CompanyEntity updated = CompanyFake.fakeEntity(); updated.setId(id); updated.setSlug("acme-corp");
        doReturn(Optional.of(existing)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        service.update(input);

        AuditEventDraft draft = capturedCompanyDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_UPDATED);
        assertThat(draft.resourceId()).isEqualTo(id);
        // platform scope (null company in context): override carries the result id
        assertThat(draft.companyId()).isEqualTo(id);
    }

    @Test
    void whenPatchStatusAudit_thenRecordsUpdatedWithStatus() {
        UUID id = UUID.randomUUID();
        CompanyEntity entity = CompanyFake.fakeEntity(); entity.setId(id); entity.setStatus(CompanyStatus.ACTIVE);
        CompanyEntity updated = CompanyFake.fakeEntity(); updated.setId(id); updated.setStatus(CompanyStatus.SUSPENDED);
        doReturn(Optional.of(entity)).when(repository).findById(eq(id));
        doReturn(updated).when(repository).update(any(CompanyEntity.class));

        service.patchStatus(id, CompanyStatus.SUSPENDED, "policy violation");

        AuditEventDraft draft = capturedCompanyDraft();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_UPDATED);
        assertThat(draft.details()).contains("SUSPENDED").doesNotContain("policy violation");
    }

    @Test
    void whenCreateRecorderFails_thenPropagates() {
        Company input = CompanyFake.fake(); input.setSlug("my-company"); input.setWebsite("https://example.com");
        doNothing().when(rateLimiter).checkAllowed(any(), any());
        doReturn(false).when(repository).existsByDocument(any());
        doReturn(false).when(repository).existsBySlug(any());
        doReturn(CompanyFake.fakeEntity()).when(repository).save(any(CompanyEntity.class));
        doThrow(new AuditUnavailableException("audit unavailable")).when(auditRecorder).record(any(AuditEventDraft.class));

        assertThatThrownBy(() -> service.create(input)).isInstanceOf(AuditUnavailableException.class);
    }

}
