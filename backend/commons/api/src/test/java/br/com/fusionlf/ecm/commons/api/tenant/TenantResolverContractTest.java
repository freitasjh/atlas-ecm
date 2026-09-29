package br.com.fusionlf.ecm.commons.api.tenant;

import br.com.fusionlf.ecm.commons.api.enumeration.ErrorCode;
import br.com.fusionlf.ecm.commons.api.exceptions.TenantSuspendedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.lang.reflect.Modifier;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TenantResolverContractTest {

    @Test
    @DisplayName("whenPortDefined_thenIsInterfaceWithoutInfraImports")
    void whenPortDefined_thenIsInterfaceWithoutInfraImports() {
        assertThat(TenantResolver.class.isInterface()).isTrue();
        assertThat(Modifier.isPublic(TenantResolver.class.getModifiers())).isTrue();
        for (var method : TenantResolver.class.getDeclaredMethods()) {
            for (var paramType : method.getParameterTypes()) {
                assertThat(paramType.getName()).doesNotStartWith("jakarta.persistence");
            }
        }
    }

    @Test
    @DisplayName("whenResolvingTenant_thenCompanyIdUserIdRolesExposed")
    void whenResolvingTenant_thenCompanyIdUserIdRolesExposed() throws NoSuchMethodException {
        assertThat(TenantResolver.class.getMethod("getCurrentCompanyId").getReturnType())
                .isEqualTo(UUID.class);
        assertThat(TenantResolver.class.getMethod("getCurrentUserId").getReturnType())
                .isEqualTo(UUID.class);
        assertThat(TenantResolver.class.getMethod("getCurrentCompanyUserId").getReturnType())
                .isEqualTo(UUID.class);
        assertThat(TenantResolver.class.getMethod("getCurrentRoles").getReturnType())
                .isEqualTo(List.class);
    }

    @Test
    @DisplayName("whenTenantSuspended_thenExceptionCarries422")
    void whenTenantSuspended_thenExceptionCarries422() {
        TenantSuspendedException exception = new TenantSuspendedException("tenant-1");

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(exception.getMessage()).contains("tenant-1");
    }

    @Test
    @DisplayName("whenErrorCodeKnown_thenTenantSuspendedPresent")
    void whenErrorCodeKnown_thenTenantSuspendedPresent() {
        assertThat(ErrorCode.TENANT_SUSPENDED.getCode()).isEqualTo("TENANT_SUSPENDED");
    }
}
