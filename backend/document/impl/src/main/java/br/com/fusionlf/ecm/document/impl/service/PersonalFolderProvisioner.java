package br.com.fusionlf.ecm.document.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * BE-08 — materialises the "Meus Documentos" folder of an ACTIVE membership (ADR-022 rev.3).
 *
 * <p>The folder is provisioned <b>in the onboarding transaction</b>, never lazily: it is a real row
 * ({@code owner_company_user_id} = the membership, {@code inherit_permissions = FALSE}) whose owner
 * receives the single {@code MANAGE} grant — the only grant the personal area ever carries (the veto
 * refuses every other subject). The grant is written by the existing
 * {@link NodeGrantService#ensureCreatorManage} with a {@code null} origin, the exact shape the
 * runtime create path uses (SPEC §12.5), so backfill, runtime and convergence agree.</p>
 *
 * <p>Idempotent by construction: a second call for the same membership finds the existing folder and
 * is a no-op. The caller (the event listener) additionally guards delivery with
 * {@code processed_event}, so a redelivery never even reaches this method.</p>
 *
 * <p>The physical name is unique per {@code (company, parent=root)} — the strict derivation
 * {@code displayName + ' · ' + companyUserId} respects {@code uq_folders_company_parent_name}; the
 * API/UI always display the fixed {@link #DISPLAY_NAME}.</p>
 */
@Service
public class PersonalFolderProvisioner {

    private static final Logger log = LoggerFactory.getLogger(PersonalFolderProvisioner.class);

    /**
     * Fixed label shown by the API/UI; the physical {@code name} appends the membership id. Sourced
     * from the {@code document/api} contract ({@link Folder#PERSONAL_DISPLAY_NAME}) so the label the
     * provisioner writes and the one the API maps never drift.
     */
    public static final String DISPLAY_NAME = Folder.PERSONAL_DISPLAY_NAME;

    private final FolderRepository folderRepository;
    private final NodeGrantService grantService;

    public PersonalFolderProvisioner(FolderRepository folderRepository, NodeGrantService grantService) {
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
        this.grantService = Objects.requireNonNull(grantService, "grantService must not be null");
    }

    /**
     * Creates the personal folder of {@code companyUserId} when absent. Joins the caller's
     * transaction ({@code MANDATORY}): the membership, the folder, its grant and the
     * {@code processed_event} marker commit together, or none of them does (RNF-03).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void provision(UUID companyId, UUID companyUserId) {
        if (companyId == null || companyUserId == null) {
            throw new DomainException("Personal folder provision requires company and membership");
        }
        // Pre-condition (INV-B1-3): the tenant root exists. A membership without a root is a broken
        // tenant, and provisioning outside it would create an orphan area — fail closed instead.
        FolderEntity root = folderRepository.findRootByCompany(companyId)
                .orElseThrow(() -> new DomainException("Personal folder provision requires the tenant root"));
        if (folderRepository.findPersonalByCompanyAndOwner(companyId, companyUserId).isPresent()) {
            log.info("personal_folder_action=SKIP companyId={} companyUserId={} reason=already-provisioned",
                    companyId, companyUserId);
            return;
        }

        FolderEntity entity = new FolderEntity();
        entity.setCompanyId(companyId);
        entity.setParentId(root.getId());
        entity.setCode(FolderCode.CUSTOM);
        entity.setName(personalName(companyUserId));
        entity.setDepth(root.getDepth() + 1);
        entity.setPath(root.getPath() + "pending/");
        entity.setOwnerCompanyUserId(companyUserId);
        entity.setInheritPermissions(false);

        FolderEntity saved = folderRepository.save(entity);
        saved.setPath(root.getPath() + saved.getId() + "/");
        FolderEntity persisted = folderRepository.update(saved);

        grantService.ensureCreatorManage(companyId, ResourceType.FOLDER, persisted.getId(), companyUserId, null);
        log.info("personal_folder_action=PROVISION companyId={} companyUserId={} folderId={}",
                companyId, companyUserId, persisted.getId());
    }

    /**
     * Physical name of the personal folder: the fixed display label plus the membership id, unique
     * per {@code (company, parent=root)} under {@code uq_folders_company_parent_name}.
     */
    public static String personalName(UUID companyUserId) {
        return DISPLAY_NAME + " \u00b7 " + companyUserId;
    }
}
