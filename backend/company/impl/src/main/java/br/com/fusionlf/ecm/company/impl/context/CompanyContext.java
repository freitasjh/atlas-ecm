package br.com.fusionlf.ecm.company.impl.context;

import java.util.UUID;

public final class CompanyContext {

    private static final ThreadLocal<UUID> CURRENT_COMPANY_ID = new ThreadLocal<>();

    private CompanyContext() {
    }

    public static void setCurrentCompanyId(UUID companyId) {
        CURRENT_COMPANY_ID.set(companyId);
    }

    public static UUID getCurrentCompanyId() {
        return CURRENT_COMPANY_ID.get();
    }

    public static void clear() {
        CURRENT_COMPANY_ID.remove();
    }
}
