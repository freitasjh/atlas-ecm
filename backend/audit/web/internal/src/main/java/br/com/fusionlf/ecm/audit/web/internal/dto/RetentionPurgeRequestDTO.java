package br.com.fusionlf.ecm.audit.web.internal.dto;

import jakarta.validation.constraints.AssertTrue;

import java.util.UUID;

/**
 * Body of {@code POST /internal/audit/retention/purge-runs} (ADR-001, SPEC
 * section 8.1 frozen shape). {@code companyId} is an explicit target honored
 * only for a PLATFORM_ADMIN actor (a foreign value by a non-platform actor
 * answers the anti-oracle 404 in the service); {@code null} targets the
 * ambient {@code CompanyContext} tenant. {@code global=true} requests an
 * all-tenant run and requires PLATFORM_ADMIN (403 otherwise). Actor identity
 * is never accepted here: the service derives {@code requested_by} from the
 * context.
 */
public class RetentionPurgeRequestDTO {

    private UUID companyId;
    private boolean global;

    public RetentionPurgeRequestDTO() {
    }

    public RetentionPurgeRequestDTO(UUID companyId, boolean global) {
        this.companyId = companyId;
        this.global = global;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public boolean isGlobal() {
        return global;
    }

    public void setGlobal(boolean global) {
        this.global = global;
    }

    /**
     * F12: {@code global=true} and an explicit {@code companyId} are mutually
     * exclusive scopes — a global run has no tenant by definition. Class-level
     * guard so the contradiction answers 400 at bean validation, never a
     * service-decided scope.
     */
    @AssertTrue(message = "global=true cannot be combined with an explicit companyId")
    public boolean isScopeConsistent() {
        return !(global && companyId != null);
    }
}
