package br.com.fusionlf.ecm.accesscontrol.web.internal.controller;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceResult;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.accesscontrol.api.service.PermissionApplicationService;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantListResponseDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveRequestDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.mapper.NodePermissionWebMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Single collaborator behind the folder and document permission endpoints (B6.2).
 *
 * <p>Both controllers declare nothing but the L1 code, the {@code /internal} path and the HTTP verb,
 * so the two endpoints can never drift: there is one implementation of the tenant scope, one of the
 * payload contract and one delegation to the application service.</p>
 *
 * <p>No ACL rule lives here. Every authorization decision - {@code 404} anti-oracle,
 * {@code 403} MANAGE, {@code 422} semantics, {@code 409} conflict, {@code 503} infrastructure - is
 * taken by {@link PermissionApplicationService} (writes), by {@link NodeGrantService} (reads and
 * inheritance) and by the {@code AclGate} behind them. This class resolves the tenant scope,
 * translates the DTO into the canonical command and maps the result back.</p>
 */
@Component
public class PermissionEndpointSupport {

    private static final List<PermissionWarning> NO_WARNINGS = List.of();

    private final PermissionApplicationService applicationService;
    private final NodeGrantService grantService;
    private final NodeInheritanceReader inheritanceReader;
    private final NodePermissionWebMapper mapper;

    public PermissionEndpointSupport(PermissionApplicationService applicationService,
                                     NodeGrantService grantService,
                                     NodeInheritanceReader inheritanceReader) {
        this.applicationService = Objects.requireNonNull(applicationService, "applicationService must not be null");
        this.grantService = Objects.requireNonNull(grantService, "grantService must not be null");
        this.inheritanceReader = Objects.requireNonNull(inheritanceReader, "inheritanceReader must not be null");
        this.mapper = NodePermissionWebMapper.of();
    }

    /** P1/P5: read the grant set of a node. L2 MANAGE is enforced by the grant service. */
    public GrantListResponseDTO list(ResourceType type, UUID resourceId) {
        UUID companyId = requireCompanyId();
        UUID actor = requireActor();
        return response(companyId, type, resourceId,
                grantService.list(companyId, type, resourceId, actor), NO_WARNINGS);
    }

    /** P2/P6: replace the complete grant set through the canonical application service. */
    public GrantListResponseDTO replace(ResourceType type, UUID resourceId, GrantSaveRequestDTO request) {
        UUID companyId = requireCompanyId();
        UUID actor = requireActor();
        PermissionReplaceCommand command = mapper.toReplaceCommand(type, resourceId, companyId, actor, request);
        PermissionReplaceResult result = applicationService.replaceAll(command);
        return response(companyId, type, resourceId, result.grants(), result.warnings());
    }

    /**
     * P3/P7: inheritance belongs to the document aggregate and stays outside the B6.1 write
     * contract (DEV-03), so it keeps delegating to the grant service.
     */
    public GrantListResponseDTO setInheritance(ResourceType type, UUID resourceId, boolean inherit) {
        UUID companyId = requireCompanyId();
        UUID actor = requireActor();
        grantService.setInheritance(companyId, type, resourceId, inherit, actor);
        return response(companyId, type, resourceId,
                grantService.list(companyId, type, resourceId, actor), NO_WARNINGS);
    }

    /** P4/P8: single grant removal through the canonical application service. */
    public void deleteGrant(ResourceType type, UUID resourceId, UUID grantId, String idempotencyKey) {
        UUID companyId = requireCompanyId();
        UUID actor = requireActor();
        PermissionDeleteCommand command = mapper.toDeleteCommand(type, resourceId, grantId, companyId, actor,
                idempotencyKey);
        applicationService.deleteGrant(command);
    }

    private GrantListResponseDTO response(UUID companyId, ResourceType type, UUID resourceId,
                                          List<GrantView> views, List<PermissionWarning> warnings) {
        return mapper.toListResponse(type, resourceId,
                inheritanceReader.inheritPermissions(companyId, type, resourceId), views, warnings);
    }

    private UUID requireCompanyId() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        if (companyId == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return companyId;
    }

    private UUID requireActor() {
        UUID actor = CompanyContext.getCurrentCompanyUserId();
        if (actor == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        return actor;
    }
}
