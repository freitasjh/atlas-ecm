package br.com.fusionlf.ecm.document.api.port;

import java.util.UUID;

public interface TenantStatusProvider {

    boolean isSuspended(UUID companyId);
}
