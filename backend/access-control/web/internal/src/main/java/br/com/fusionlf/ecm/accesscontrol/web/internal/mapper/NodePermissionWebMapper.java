package br.com.fusionlf.ecm.accesscontrol.web.internal.mapper;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand.GrantCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectRef;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.AclWarningDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantListResponseDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveItemDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveRequestDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantViewDTO;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Web mappers of the ACL internal endpoints: HTTP DTO to application command and application
 * result to HTTP response.
 *
 * <p>The mapper owns the <b>structural</b> classification only. It never answers {@code 404},
 * {@code 403}, {@code 409} or {@code 422}, so no payload shape can decide the outcome before the
 * resource and the {@code MANAGE} grant are resolved:</p>
 * <ol>
 *   <li>{@code 400} structural - a grant with no capability representation at all;</li>
 *   <li>{@code 400} structural - a missing {@code idempotencyKey} on the canonical contract;</li>
 *   <li>everything else is decided by the application service, which resolves {@code 404} and
 *       {@code 403} before {@code 422}, and {@code 422} before {@code 409}. A legacy
 *       {@code level}/{@code read}/{@code write} shape is only <b>marked</b> here
 *       ({@code nonCanonicalShape}) and rejected as {@code 422} by the service, after
 *       {@code requireManage} (B6.2 fix).</li>
 * </ol>
 */
public final class NodePermissionWebMapper {

    private static final NodePermissionWebMapper INSTANCE = new NodePermissionWebMapper();

    private NodePermissionWebMapper() {
    }

    public static NodePermissionWebMapper of() {
        return INSTANCE;
    }

    public PermissionReplaceCommand toReplaceCommand(ResourceType type,
                                                     UUID resourceId,
                                                     UUID companyId,
                                                     UUID actor,
                                                     GrantSaveRequestDTO request) {
        List<GrantSaveItemDTO> items = itemsOf(request);
        List<GrantCommand> grants = toGrantCommands(items);
        requireIdempotencyKey(request.getIdempotencyKey());
        return new PermissionReplaceCommand(companyId, type, resourceId, actor,
                request.getIdempotencyKey().trim(), AclPayloadContract.CANONICAL,
                request.getConfirmPublicExposure(), grants, hasLegacyShape(items));
    }

    public PermissionDeleteCommand toDeleteCommand(ResourceType type,
                                                   UUID resourceId,
                                                   UUID grantId,
                                                   UUID companyId,
                                                   UUID actor,
                                                   String idempotencyKey) {
        requireIdempotencyKey(idempotencyKey);
        return new PermissionDeleteCommand(companyId, type, resourceId, grantId, actor,
                idempotencyKey.trim(), AclPayloadContract.CANONICAL);
    }

    private List<GrantSaveItemDTO> itemsOf(GrantSaveRequestDTO request) {
        if (request == null || request.getGrants() == null) {
            return List.of();
        }
        return request.getGrants();
    }

    private List<GrantCommand> toGrantCommands(List<GrantSaveItemDTO> items) {
        List<GrantCommand> commands = new ArrayList<>(items.size());
        for (GrantSaveItemDTO item : items) {
            commands.add(new GrantCommand(subjectOf(item), capabilitiesOf(item)));
        }
        return commands;
    }

    private SubjectRef subjectOf(GrantSaveItemDTO item) {
        if (item == null || item.getSubjectType() == null) {
            throw new AclPayloadException(AclPayloadException.PERMISSIONS_REQUIRED);
        }
        return switch (item.getSubjectType()) {
            case USER -> SubjectRef.ofUser(item.getSubjectUserId());
            case GROUP -> SubjectRef.ofGroup(item.getSubjectGroupId());
            case EVERYONE -> SubjectRef.everyone();
        };
    }

    /**
     * Structural check of the capabilities of one grant. A grant without {@code permissions} and
     * without any legacy shape carries no capability at all, which is the {@code 400} case of
     * ADR-018. A legacy shape yields empty capabilities and marks the whole request as
     * non-canonical, so the application service rejects it as {@code 422} after {@code requireManage}
     * and nothing derived from it can ever be persisted. The cumulativeness of a declared
     * capability set is a semantic decision owned by the application service.
     */
    private AclCapabilities capabilitiesOf(GrantSaveItemDTO item) {
        if (item.getPermissions() == null) {
            if (item.hasLegacyLevelShape()) {
                return AclCapabilities.none();
            }
            throw new AclPayloadException(AclPayloadException.PERMISSIONS_REQUIRED);
        }
        return AclCapabilities.of(item.getPermissions());
    }

    private void requireIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new AclPayloadException(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED);
        }
    }

    /**
     * {@code level} and the {@code read}/{@code write} booleans are not accepted inputs (ADR-018
     * C1). They are never converted into capabilities: the command is marked non-canonical so the
     * application service answers {@code 422 ACL_NON_CANONICAL_PAYLOAD} only after the resource and
     * {@code MANAGE} are resolved, and a legacy client can never obtain an authorization by
     * accident.
     */
    private boolean hasLegacyShape(List<GrantSaveItemDTO> items) {
        for (GrantSaveItemDTO item : items) {
            if (item != null && item.hasLegacyLevelShape()) {
                return true;
            }
        }
        return false;
    }

    public GrantViewDTO toViewDTO(GrantView view) {
        if (view == null) {
            return null;
        }
        GrantViewDTO dto = new GrantViewDTO();
        dto.setId(view.id());
        dto.setSubjectType(view.subjectType());
        dto.setSubjectUserId(view.subjectUserId());
        dto.setSubjectGroupId(view.subjectGroupId());
        dto.setSubjectLabel(view.subjectLabel());
        dto.setLevel(view.level());
        dto.setGrantedBy(view.grantedBy());
        dto.setCreatedAt(view.createdAt());
        return dto;
    }

    public GrantListResponseDTO toListResponse(ResourceType type, UUID resourceId, boolean inheritPermissions,
                                               List<GrantView> views, List<PermissionWarning> warnings) {
        GrantListResponseDTO response = new GrantListResponseDTO();
        response.setResourceType(type);
        response.setResourceId(resourceId);
        response.setInheritPermissions(inheritPermissions);
        response.setGrants(views == null ? List.of() : views.stream().map(this::toViewDTO).toList());
        response.setWarnings(AclWarningDTO.of(warnings));
        return response;
    }
}
