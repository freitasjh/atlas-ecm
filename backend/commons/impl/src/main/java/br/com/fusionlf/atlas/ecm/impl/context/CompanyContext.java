package br.com.fusionlf.atlas.ecm.impl.context;

import java.util.List;
import java.util.UUID;

public final class CompanyContext {

    private static final ThreadLocal<UUID> CURRENT_COMPANY_ID = new ThreadLocal<>();
    private static final ThreadLocal<UUID> CURRENT_USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<UUID> CURRENT_COMPANY_USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<List<String>> CURRENT_ROLES = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> AUDIT_SUPPRESSED = new ThreadLocal<>();

    private CompanyContext() {
    }

    public static void set(UUID companyId, UUID userId, List<String> roles) {
        set(companyId, userId, null, roles);
    }

    public static void set(UUID companyId, UUID userId, UUID companyUserId, List<String> roles) {
        CURRENT_COMPANY_ID.set(companyId);
        CURRENT_USER_ID.set(userId);
        CURRENT_COMPANY_USER_ID.set(companyUserId);
        CURRENT_ROLES.set(roles);
    }

    public static void setCurrentCompanyId(UUID companyId) {
        CURRENT_COMPANY_ID.set(companyId);
    }

    public static UUID getCurrentCompanyId() {
        return CURRENT_COMPANY_ID.get();
    }

    public static void setCurrentUserId(UUID userId) {
        CURRENT_USER_ID.set(userId);
    }

    public static UUID getCurrentUserId() {
        return CURRENT_USER_ID.get();
    }

    public static void setCurrentCompanyUserId(UUID companyUserId) {
        CURRENT_COMPANY_USER_ID.set(companyUserId);
    }

    public static UUID getCurrentCompanyUserId() {
        return CURRENT_COMPANY_USER_ID.get();
    }

    public static void setCurrentRoles(List<String> roles) {
        CURRENT_ROLES.set(roles);
    }

    public static List<String> getCurrentRoles() {
        List<String> roles = CURRENT_ROLES.get();
        return roles == null ? List.of() : roles;
    }

    /**
     * C-10 batch 5.1: marks this call context as an internal composite flow whose nested
     * writes must NOT emit their own audit rows (public registration emits exactly one
     * COMPANY_REGISTERED row owned by RegistrationServiceImpl). The suppressing scope owns
     * clearing this flag in a finally block; {@link #clear()} deliberately does not touch
     * it -- registration clears the tenant context manually around createDirect and that
     * must not drop suppression mid-operation.
     */
    public static void suppressAudit() {
        AUDIT_SUPPRESSED.set(Boolean.TRUE);
    }

    public static void clearAuditSuppression() {
        AUDIT_SUPPRESSED.remove();
    }

    public static boolean isAuditSuppressed() {
        return Boolean.TRUE.equals(AUDIT_SUPPRESSED.get());
    }

    public static boolean isPlatformAdmin() {
        return getCurrentRoles().contains("PLATFORM_ADMIN");
    }

    public static void clear() {
        CURRENT_COMPANY_ID.remove();
        CURRENT_USER_ID.remove();
        CURRENT_COMPANY_USER_ID.remove();
        CURRENT_ROLES.remove();
    }
}
