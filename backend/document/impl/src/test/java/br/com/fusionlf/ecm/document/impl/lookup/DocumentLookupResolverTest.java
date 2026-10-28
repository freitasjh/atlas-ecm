package br.com.fusionlf.ecm.document.impl.lookup;

import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataLookupUnavailableException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * BE-23 — {@link DocumentLookupResolver}: steps 1-4 of SPEC §3.4, one single {@code 503} block
 * (SPEC §3.4.1) and the chain captured by {@code ArgumentCaptor} (ADRENDO-03 §5.1).
 *
 * <p>The chain assertion is the only one that fails deterministically with the wrong chain: a pure
 * {@code folderChain(parent)} drops the parent node itself ({@code parseAncestorIds} removes the
 * self id), so {@code chain.get(0)} would be the <b>grand-parent</b> and its {@code id}/{@code
 * depth} diverge. The integration test alone passes with the wrong chain, because the actor there
 * holds a node-local grant on the target.</p>
 */
@ExtendWith(MockitoExtension.class)
class DocumentLookupResolverTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final UUID LOOKUP_TYPE = UUID.randomUUID();
    private static final UUID PARENT_FOLDER = UUID.randomUUID();
    private static final UUID SUBJECT_USER = UUID.randomUUID();

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private AclContextAssembler aclContextAssembler;
    @Mock
    private AclGate aclGate;

    private final NodeSubject subject = new NodeSubject(COMPANY, SUBJECT_USER, List.of());

    // ------------------------------------------------------------------ step 1 + chain

    @Test
    @DisplayName("deleted target with READ -> true, chain from the including-deleted assembler, never load()")
    @SuppressWarnings("unchecked")
    void whenTargetDeletedWithRead_thenTrueAndChainIsTheParentNodeFirst() {
        DocumentLookupResolver resolver = resolver(true);
        FolderEntity parentFolder = parentFolder();
        List<PathNode> chain = List.of(
                new PathNode(parentFolder.getId(), parentFolder.getDepth(), parentFolder.isInheritPermissions()),
                new PathNode(UUID.randomUUID(), 0, true));
        doReturn(Optional.of(document(TARGET, LOOKUP_TYPE, LocalDateTime.now())))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);
        doReturn(subject).when(aclContextAssembler).currentSubject();
        doReturn(chain).when(aclContextAssembler).documentChainIncludingDeleted(TARGET, COMPANY);
        doReturn(new EffectivePermission(PermissionLevel.READ, false, PARENT_FOLDER))
                .when(aclGate).loadIncludingDeletedTarget(eq(subject), eq(ResourceType.DOCUMENT),
                        eq(TARGET), anyList());

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isTrue();

        ArgumentCaptor<List<PathNode>> captor = ArgumentCaptor.forClass(List.class);
        verify(aclGate).loadIncludingDeletedTarget(eq(subject), eq(ResourceType.DOCUMENT), eq(TARGET),
                captor.capture());
        List<PathNode> captured = captor.getValue();
        assertThat(captured.get(0).id())
                .as("chain.get(0) is the parent folder; a pure folderChain(parent) starts at the grand-parent")
                .isEqualTo(parentFolder.getId());
        assertThat(captured.get(0).inheritPermissions()).isEqualTo(parentFolder.isInheritPermissions());
        assertThat(captured.get(0).depth()).isEqualTo(parentFolder.getDepth());
        assertThat(captured).hasSize(2);

        verify(aclGate, never()).load(any(), any(), any(), any());
        verify(aclContextAssembler).documentChainIncludingDeleted(TARGET, COMPANY);
        verify(aclContextAssembler, never()).documentChain(any(), any());
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
    }

    @Test
    @DisplayName("target absent for the tenant -> false, no ACL at all")
    void whenTargetMissing_thenFalseWithoutAcl() {
        DocumentLookupResolver resolver = resolver(true);
        doReturn(Optional.empty()).when(documentRepository)
                .findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();

        verifyNoInteractions(aclContextAssembler, aclGate);
        verify(documentRepository, never()).findActiveByIdAndCompany(any(), any());
    }

    @Test
    @DisplayName("document type diverges -> false and zero ACL work (comparison in Java)")
    void whenTypeMismatch_thenFalseWithoutAcl() {
        DocumentLookupResolver resolver = resolver(true);
        doReturn(Optional.of(document(TARGET, UUID.randomUUID(), null)))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();

        verifyNoInteractions(aclContextAssembler, aclGate);
    }

    // ------------------------------------------------------------------ step 4 verdicts

    @Test
    @DisplayName("null permission -> deny (false), never 503")
    void whenPermissionIsNull_thenFalse() {
        DocumentLookupResolver resolver = resolver(true);
        stubAclPath();
        doReturn(null).when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();
    }

    @Test
    @DisplayName("null level -> deny (false), never 503")
    void whenLevelIsNull_thenFalse() {
        DocumentLookupResolver resolver = resolver(true);
        stubAclPath();
        doReturn(new EffectivePermission(null, false, PARENT_FOLDER))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();
    }

    // ------------------------------------------------------------------ the single 503 block

    @Test
    @DisplayName("O1: enforcement disabled -> MetadataLookupUnavailableException (503)")
    void whenEnforcementDisabled_then503() {
        DocumentLookupResolver resolver = resolver(false);

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);

        verifyNoInteractions(documentRepository, aclContextAssembler, aclGate);
    }

    @Test
    @DisplayName("O1: gate dependency absent -> 503 instead of NPE")
    void whenAclGateMissing_then503() {
        DocumentLookupResolver resolver = new DocumentLookupResolver(documentRepository,
                aclContextAssembler, null, new AclSubjectRequestCache(), true);

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);
    }

    @Test
    @DisplayName("O0: infrastructure failure on the step-1 read -> 503, never the 500 catch-all")
    void whenStepOneReadFails_then503() {
        DocumentLookupResolver resolver = resolver(true);
        doThrow(new IllegalStateException("connection pool exhausted"))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .as("the step-1 read must sit INSIDE the 503 block (SPEC §3.4.1 O0)")
                .isInstanceOf(MetadataLookupUnavailableException.class)
                .satisfies(thrown -> assertThat(((BaseException) thrown).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("O0: a 503 raised by the step-1 read is rethrown neutrally")
    void whenStepOneReadRaises503_then503() {
        DocumentLookupResolver resolver = resolver(true);
        doThrow(new BaseException("pool unavailable", HttpStatus.SERVICE_UNAVAILABLE))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);
    }

    @Test
    @DisplayName("O3: inconsistent chain snapshot (503) -> neutral 503")
    void whenChainSnapshotUnavailable_then503() {
        DocumentLookupResolver resolver = resolver(true);
        doReturn(Optional.of(document(TARGET, LOOKUP_TYPE, null)))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);
        doThrow(new BaseException("ACL inheritance snapshot is unavailable", HttpStatus.SERVICE_UNAVAILABLE))
                .when(aclContextAssembler).documentChainIncludingDeleted(TARGET, COMPANY);

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);

        verify(aclGate, never()).loadIncludingDeletedTarget(any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("O4/O5: ACL unavailable (503 or runtime from a reader that does not implement) -> neutral 503")
    void whenAclUnavailable_then503() {
        DocumentLookupResolver resolver = resolver(true);
        stubAclPath();
        doThrow(new BaseException("ACL permission resolution is unavailable", HttpStatus.SERVICE_UNAVAILABLE))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);
    }

    @Test
    @DisplayName("O5: reader default throws UnsupportedOperationException -> 503, never a silent fallback")
    void whenReaderDoesNotImplementIncludingDeleted_then503() {
        DocumentLookupResolver resolver = resolver(true);
        stubAclPath();
        doThrow(new UnsupportedOperationException("inclusive-deleted read not implemented"))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        assertThatThrownBy(() -> resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY))
                .isInstanceOf(MetadataLookupUnavailableException.class);
    }

    @Test
    @DisplayName("a 404 from the snapshot is converted to deny, never rethrown (INV-F4)")
    void whenSnapshotRaises404_thenFalse() {
        DocumentLookupResolver resolver = resolver(true);
        doReturn(Optional.of(document(TARGET, LOOKUP_TYPE, null)))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);
        doThrow(new TenantResourceNotFoundException("Resource not found"))
                .when(aclContextAssembler).documentChainIncludingDeleted(TARGET, COMPANY);

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();
    }

    @Test
    @DisplayName("a 404 from the gate is converted to deny, never rethrown (INV-F4)")
    void whenGateRaises404_thenFalse() {
        DocumentLookupResolver resolver = resolver(true);
        stubAclPath();
        doThrow(new TenantResourceNotFoundException("Resource not found"))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, COMPANY)).isFalse();
    }

    // ------------------------------------------------------------------ RNF-MR-01(b)

    @Test
    @DisplayName("three elements in one request -> the subject is resolved once (cache double, not a mock)")
    void whenThreeElements_thenSubjectResolvedOnce() {
        MemoizingSubjectCache cache = new MemoizingSubjectCache();
        DocumentLookupResolver resolver = new DocumentLookupResolver(documentRepository,
                aclContextAssembler, aclGate, cache, true);
        List<UUID> targets = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        for (UUID target : targets) {
            doReturn(Optional.of(document(target, LOOKUP_TYPE, null)))
                    .when(documentRepository).findByIdAndCompanyIncludingDeleted(target, COMPANY);
            doReturn(List.of(new PathNode(PARENT_FOLDER, 1, true)))
                    .when(aclContextAssembler).documentChainIncludingDeleted(target, COMPANY);
        }
        doReturn(subject).when(aclContextAssembler).currentSubject();
        doReturn(new EffectivePermission(PermissionLevel.READ, false, PARENT_FOLDER))
                .when(aclGate).loadIncludingDeletedTarget(any(), any(), any(), anyList());

        for (UUID target : targets) {
            assertThat(resolver.canReference(target, LOOKUP_TYPE, COMPANY)).isTrue();
        }

        assertThat(cache.getSupplierRuns()).isEqualTo(1);
        verify(aclContextAssembler, times(1)).currentSubject();
        verify(aclGate, times(3)).loadIncludingDeletedTarget(any(), any(), any(), anyList());
    }

    // ------------------------------------------------------------------ inputs

    @Test
    @DisplayName("null arguments -> deny (false), no query and no ACL work")
    void whenArgumentsAreNull_thenFalse() {
        DocumentLookupResolver resolver = resolver(true);

        assertThat(resolver.canReference(null, LOOKUP_TYPE, COMPANY)).isFalse();
        assertThat(resolver.canReference(TARGET, null, COMPANY)).isFalse();
        assertThat(resolver.canReference(TARGET, LOOKUP_TYPE, null)).isFalse();

        verifyNoInteractions(documentRepository, aclContextAssembler, aclGate);
    }

    // ------------------------------------------------------------------ fixtures

    private DocumentLookupResolver resolver(boolean enforcementEnabled) {
        return new DocumentLookupResolver(documentRepository, aclContextAssembler, aclGate,
                new AclSubjectRequestCache(), enforcementEnabled);
    }

    private void stubAclPath() {
        doReturn(Optional.of(document(TARGET, LOOKUP_TYPE, null)))
                .when(documentRepository).findByIdAndCompanyIncludingDeleted(TARGET, COMPANY);
        doReturn(subject).when(aclContextAssembler).currentSubject();
        doReturn(List.of(new PathNode(PARENT_FOLDER, 1, true)))
                .when(aclContextAssembler).documentChainIncludingDeleted(TARGET, COMPANY);
    }

    private static DocumentEntity document(UUID id, UUID documentTypeId, LocalDateTime deletedAt) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setCompanyId(COMPANY);
        entity.setDocumentTypeId(documentTypeId);
        entity.setParentFolderId(PARENT_FOLDER);
        entity.setDeletedAt(deletedAt);
        return entity;
    }

    private static FolderEntity parentFolder() {
        FolderEntity folder = new FolderEntity();
        folder.setId(PARENT_FOLDER);
        folder.setCompanyId(COMPANY);
        folder.setDepth(1);
        folder.setInheritPermissions(false);
        return folder;
    }

    /**
     * Test double, deliberately not a Mockito mock: the contract under test is "the resolver asks
     * the cache once per element and the cache answers with one supplier execution", and a mock
     * would answer that by construction. Memoising per company is what the real request-scoped
     * holder does inside one request.
     */
    private static final class MemoizingSubjectCache extends AclSubjectRequestCache {

        private final Map<UUID, NodeSubject> byCompany = new LinkedHashMap<>();
        private final List<UUID> resolvedCompanies = new ArrayList<>();

        @Override
        public NodeSubject resolve(UUID companyId, Supplier<NodeSubject> supplier) {
            NodeSubject cached = byCompany.get(companyId);
            if (cached != null) {
                return cached;
            }
            NodeSubject resolved = supplier.get();
            byCompany.put(companyId, resolved);
            resolvedCompanies.add(companyId);
            return resolved;
        }

        private int getSupplierRuns() {
            return resolvedCompanies.size();
        }
    }
}
