package br.com.fusionlf.ecm.audit.web.internal.dto;

import br.com.fusionlf.ecm.audit.api.domain.RunKind;
import br.com.fusionlf.ecm.audit.api.domain.RunStatus;
import br.com.fusionlf.ecm.audit.api.service.RetentionPurgeRunView;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * One manual purge run as the API exposes it (ADR-001, SPEC section 8.1):
 * response of the request endpoint (201 — carries {@code runId} +
 * {@code confirmationHash} + the dry counts snapshot) and of the confirm
 * endpoint (200 — final status and counts). {@code counts} is the frozen
 * JSONB schema of SPEC section 5.4, passed through verbatim: the requester
 * confirms against these numbers, so the snapshot must not be re-shaped.
 */
public class RetentionPurgeRunResponseDTO {

    private UUID runId;
    private RunKind runKind;
    private RunStatus status;
    private boolean dryRun;
    private UUID companyId;
    private String confirmationHash;
    private Map<String, Object> counts;
    private UUID requestedBy;
    private UUID approvedBy;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;

    public RetentionPurgeRunResponseDTO() {
    }

    public static RetentionPurgeRunResponseDTO from(RetentionPurgeRunView view) {
        RetentionPurgeRunResponseDTO dto = new RetentionPurgeRunResponseDTO();
        dto.runId = view.runId();
        dto.runKind = view.runKind();
        dto.status = view.status();
        dto.dryRun = view.dryRun();
        dto.companyId = view.companyId();
        dto.confirmationHash = view.confirmationHash();
        dto.counts = view.counts();
        dto.requestedBy = view.requestedBy();
        dto.approvedBy = view.approvedBy();
        dto.startedAt = view.startedAt();
        dto.finishedAt = view.finishedAt();
        return dto;
    }

    public UUID getRunId() {
        return runId;
    }

    public void setRunId(UUID runId) {
        this.runId = runId;
    }

    public RunKind getRunKind() {
        return runKind;
    }

    public void setRunKind(RunKind runKind) {
        this.runKind = runKind;
    }

    public RunStatus getStatus() {
        return status;
    }

    public void setStatus(RunStatus status) {
        this.status = status;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public void setCompanyId(UUID companyId) {
        this.companyId = companyId;
    }

    public String getConfirmationHash() {
        return confirmationHash;
    }

    public void setConfirmationHash(String confirmationHash) {
        this.confirmationHash = confirmationHash;
    }

    public Map<String, Object> getCounts() {
        return counts;
    }

    public void setCounts(Map<String, Object> counts) {
        this.counts = counts;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(UUID requestedBy) {
        this.requestedBy = requestedBy;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(UUID approvedBy) {
        this.approvedBy = approvedBy;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(OffsetDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public OffsetDateTime getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(OffsetDateTime finishedAt) {
        this.finishedAt = finishedAt;
    }
}
