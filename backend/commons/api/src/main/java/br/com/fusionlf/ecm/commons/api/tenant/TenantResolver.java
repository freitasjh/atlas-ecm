package br.com.fusionlf.ecm.commons.api.tenant;

import java.util.List;
import java.util.UUID;

public interface TenantResolver {

    UUID getCurrentCompanyId();

    UUID getCurrentUserId();

    UUID getCurrentCompanyUserId();

    List<String> getCurrentRoles();

    default boolean isPlatformAdmin() {
        return getCurrentRoles().contains("PLATFORM_ADMIN");
    }
}
