package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantOrigin;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifest;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrantSeedManifestState;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantSeedManifestEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantSeedManifestRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class NodeGrantSeedLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(NodeGrantSeedLifecycleService.class);

    private final NodeGrantRepository grantRepository;
    private final NodeGrantSeedManifestRepository manifestRepository;

    public NodeGrantSeedLifecycleService(NodeGrantRepository grantRepository,
                                         NodeGrantSeedManifestRepository manifestRepository) {
        this.grantRepository = Objects.requireNonNull(grantRepository, "grantRepository is required");
        this.manifestRepository = Objects.requireNonNull(manifestRepository, "manifestRepository is required");
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public boolean captureLegacySeed(UUID companyId, UUID grantId, String sourceMigration) {
        if (companyId == null || grantId == null) {
            throw new DomainException("companyId and grantId are required to capture a seed grant");
        }
        Optional<NodeGrantSeedManifestEntity> existing = manifestRepository
                .findByGrantIdAndCompany(companyId, grantId);
        if (existing.isPresent()) {
            return false;
        }

        NodeGrantEntity grant = grantRepository.findByIdAndCompany(companyId, grantId)
                .orElseThrow(() -> new DomainException("Seed grant not found in company"));
        LocalDateTime observedAt = grant.getCreatedAt() == null
                ? LocalDateTime.now()
                : grant.getCreatedAt();
        NodeGrantSeedManifest manifest = NodeGrantSeedManifest.capture(
                grant.getId(),
                companyId,
                grant.getResourceType(),
                grant.getResourceId(),
                grant.isSubjectEveryone(),
                PermissionLevel.fromValue(grant.getLevel()),
                grant.getGrantOrigin(),
                sourceMigration,
                observedAt);
        int inserted = manifestRepository.insertIfAbsent(toEntity(manifest));
        return inserted == 1;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int revokeCapturedLegacySeeds(UUID companyId) {
        if (companyId == null) {
            throw new DomainException("companyId is required to revoke seed grants");
        }
        List<NodeGrantSeedManifestEntity> ambiguous = manifestRepository
                .findAllByCompanyAndState(companyId, NodeGrantSeedManifestState.AMBIGUOUS);
        if (!ambiguous.isEmpty()) {
            throw new DomainException("ACL seed reversal blocked by ambiguous manifest");
        }

        List<NodeGrantSeedManifestEntity> captured = manifestRepository
                .findAllByCompanyAndState(companyId, NodeGrantSeedManifestState.CAPTURED);
        int revoked = 0;
        for (NodeGrantSeedManifestEntity manifest : captured) {
            if (!isSafeCapturedManifest(companyId, manifest)) {
                continue;
            }
            Optional<NodeGrantEntity> grant = grantRepository.findByIdAndCompany(companyId, manifest.getGrantId());
            if (grant.isEmpty() || !isProvenLegacyEveryoneGrant(grant.get(), manifest)) {
                continue;
            }

            int deleted = grantRepository.deleteByIdAndCompany(companyId, manifest.getGrantId());
            if (deleted != 1) {
                throw new DomainException("Seed grant changed during ACL reversal");
            }
            int transitioned = manifestRepository.transitionState(
                    companyId,
                    manifest.getGrantId(),
                    NodeGrantSeedManifestState.CAPTURED,
                    NodeGrantSeedManifestState.REVOKED,
                    null);
            if (transitioned != 1) {
                throw new DomainException("Seed manifest changed during ACL reversal");
            }
            revoked++;
        }
        log.info("acl_seed_reversal companyId={} revokedCount={}", companyId, revoked);
        return revoked;
    }

    private boolean isSafeCapturedManifest(UUID companyId, NodeGrantSeedManifestEntity manifest) {
        return manifest != null
                && Objects.equals(companyId, manifest.getCompanyId())
                && manifest.getGrantId() != null
                && manifest.getSourceMigration() != null
                && !manifest.getSourceMigration().isBlank()
                && manifest.getCapturedAt() != null;
    }

    private boolean isProvenLegacyEveryoneGrant(NodeGrantEntity grant,
                                                 NodeGrantSeedManifestEntity manifest) {
        return grant.isSubjectEveryone()
                && manifest.isSubjectEveryone()
                && grant.getGrantOrigin() == GrantOrigin.LEGACY_SEED
                && Objects.equals(grant.getResourceType(), manifest.getResourceType())
                && Objects.equals(grant.getResourceId(), manifest.getResourceId())
                && grant.getLevel() == manifest.getLevel();
    }

    private NodeGrantSeedManifestEntity toEntity(NodeGrantSeedManifest manifest) {
        NodeGrantSeedManifestEntity entity = new NodeGrantSeedManifestEntity();
        entity.setGrantId(manifest.getGrantId());
        entity.setCompanyId(manifest.getCompanyId());
        entity.setResourceType(manifest.getResourceType());
        entity.setResourceId(manifest.getResourceId());
        entity.setSubjectEveryone(manifest.isSubjectEveryone());
        entity.setLevel(manifest.getLevel().value());
        entity.setSourceMigration(manifest.getSourceMigration());
        entity.setState(manifest.getState());
        entity.setCreatedAt(manifest.getCreatedAt());
        entity.setCapturedAt(manifest.getCapturedAt());
        entity.setRestoredAt(manifest.getRestoredAt());
        return entity;
    }
}
