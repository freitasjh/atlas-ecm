package br.com.fusionlf.ecm.identity.api.domain;

import java.util.UUID;

/**
 * One company whose users carry cascade debt: {@code ACTIVE} memberships belonging to
 * {@code app_user} rows whose global status is no longer {@code ACTIVE}.
 */
public record GlobalBlockBackfillReport(
        int totalCompanies,
        int totalMemberships,
        java.util.List<CompanyDebt> debts
) {
    public record CompanyDebt(UUID companyId, int memberships) {
    }

    public boolean isClean() {
        return totalMemberships == 0;
    }
}
