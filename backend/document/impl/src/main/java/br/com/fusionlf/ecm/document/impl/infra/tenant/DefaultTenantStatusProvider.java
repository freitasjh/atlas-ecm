package br.com.fusionlf.ecm.document.impl.infra.tenant;

import br.com.fusionlf.ecm.document.api.port.TenantStatusProvider;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class DefaultTenantStatusProvider implements TenantStatusProvider {

    @Override
    public boolean isSuspended(UUID companyId) {
        return false;
    }
}
