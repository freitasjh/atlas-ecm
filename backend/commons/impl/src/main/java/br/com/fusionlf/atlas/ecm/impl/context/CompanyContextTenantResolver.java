package br.com.fusionlf.atlas.ecm.impl.context;

import br.com.fusionlf.ecm.commons.api.tenant.TenantResolver;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * TenantResolver adapter over the request-scoped {@link CompanyContext}
 * (ThreadLocal populated by {@code CompanyContextFilter}).
 */
@Component
public class CompanyContextTenantResolver implements TenantResolver {

    @Override
    public UUID getCurrentCompanyId() {
        return CompanyContext.getCurrentCompanyId();
    }

    @Override
    public UUID getCurrentUserId() {
        return CompanyContext.getCurrentUserId();
    }

    @Override
    public UUID getCurrentCompanyUserId() {
        return CompanyContext.getCurrentCompanyUserId();
    }

    @Override
    public List<String> getCurrentRoles() {
        return CompanyContext.getCurrentRoles();
    }
}
