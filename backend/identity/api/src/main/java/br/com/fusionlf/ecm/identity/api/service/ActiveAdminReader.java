package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;

import java.util.Collection;
import java.util.UUID;

/**
 * The single reader for the question "is this membership an active administrator?".
 *
 * <p>Canonical predicate (the only truth, copied verbatim):
 * {@code cu.status == ACTIVE AND u.globalStatus == ACTIVE AND roleCodes contains COMPANY_ADMIN}
 * (trim, case-exact).</p>
 *
 * <p>Nobody rewrites this question at its call site: a disagreement with the definition is
 * against the SPEC, and introducing a second definition is the defect, not the improvement.</p>
 */
public interface ActiveAdminReader {

    String COMPANY_ADMIN_ROLE = "COMPANY_ADMIN";

    /**
     * The canonical predicate over detached values. Trimmed, case-exact role comparison:
     * {@code " COMPANY_ADMIN "} counts, {@code "company_admin"} does not.
     */
    static boolean matches(CompanyUserStatus cuStatus, UserStatus globalStatus,
                           Collection<String> roleCodes) {
        if (cuStatus != CompanyUserStatus.ACTIVE) {
            return false;
        }
        if (globalStatus != UserStatus.ACTIVE) {
            return false;
        }
        if (roleCodes == null) {
            return false;
        }
        for (String code : roleCodes) {
            if (code != null && COMPANY_ADMIN_ROLE.equals(code.trim())) {
                return true;
            }
        }
        return false;
    }

    boolean isActiveAdmin(UUID companyUserId);

    long countActiveAdmins(UUID companyId);
}
