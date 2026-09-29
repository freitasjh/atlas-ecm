package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenantRootProvisionerImplTest {

    private static final UUID COMPANY = UUID.fromString("66000000-0000-4000-8000-000000000001");
    private static final UUID ROOT = UUID.fromString("66000000-0000-4000-8000-000000000002");

    @Mock
    private RootFolderWriter rootFolderWriter;

    @Test
    void whenProvisionRoot_thenInsertResolveAndCloseInOrder() {
        when(rootFolderWriter.findRootId(COMPANY)).thenReturn(ROOT);

        UUID result = new TenantRootProvisionerImpl(rootFolderWriter).provisionRoot(COMPANY);

        assertThat(result).isEqualTo(ROOT);
        InOrder inOrder = inOrder(rootFolderWriter);
        inOrder.verify(rootFolderWriter).insertRootIfAbsent(COMPANY, null);
        inOrder.verify(rootFolderWriter).findRootId(COMPANY);
        inOrder.verify(rootFolderWriter).closeRoot(COMPANY, ROOT);
    }

    @Test
    void whenProvisionRootWithNullCompany_thenFailClosedBeforeWriting() {
        assertThatThrownBy(() -> new TenantRootProvisionerImpl(rootFolderWriter).provisionRoot(null))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("companyId");

        verify(rootFolderWriter, never()).insertRootIfAbsent(any(), any());
    }

    @Test
    void whenRootCannotBeResolved_thenPropagateFailure() {
        when(rootFolderWriter.findRootId(COMPANY)).thenThrow(new DomainException(
                "Root seed could not resolve exactly one root"));

        assertThatThrownBy(() -> new TenantRootProvisionerImpl(rootFolderWriter).provisionRoot(COMPANY))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("exactly one root");

        verify(rootFolderWriter, never()).closeRoot(any(), any());
    }

    @Test
    void whenCloseFails_thenPropagateFailureAsDomainException() {
        when(rootFolderWriter.findRootId(COMPANY)).thenReturn(ROOT);
        org.mockito.Mockito.doThrow(new IllegalStateException("db down"))
                .when(rootFolderWriter).closeRoot(COMPANY, ROOT);

        assertThatThrownBy(() -> new TenantRootProvisionerImpl(rootFolderWriter).provisionRoot(COMPANY))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("provisioning failed");
    }
}
