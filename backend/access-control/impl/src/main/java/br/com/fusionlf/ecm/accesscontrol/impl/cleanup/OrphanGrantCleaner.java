package br.com.fusionlf.ecm.accesscontrol.impl.cleanup;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeGrantService;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.NodeGrantRepository;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Detector and purge contract for orphan {@code node_grant} rows (F4 BE-41, PM-P6).
 *
 * <p>{@code node_grant.resource_id} has no FK by design (BC boundary) so a hard-delete
 * of a folder/document (E8 purge) can orphan grants. This component detects orphans
 * with a {@code NOT EXISTS} probe against {@code folders}/{@code documents} and purges
 * them by reusing {@link NodeGrantService#deleteAllForResources} — the same contract
 * the E8 purge flow must call. Effective E8 wiring stays a tracked debt (TD-ACL-P2-05).</p>
 */
@Component
public class OrphanGrantCleaner {

    private static final Logger log = LoggerFactory.getLogger(OrphanGrantCleaner.class);

    private final NodeGrantRepository repository;
    private final NodeGrantService grantService;

    public OrphanGrantCleaner(NodeGrantRepository repository, NodeGrantService grantService) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.grantService = Objects.requireNonNull(grantService, "grantService must not be null");
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<ResourceType, List<UUID>> detectOrphans(UUID companyId, int limit) throws BaseException {
        Map<ResourceType, List<UUID>> orphans = new EnumMap<>(ResourceType.class);
        for (ResourceType type : ResourceType.values()) {
            List<UUID> ids = repository.findOrphanResourceIds(companyId, type, limit);
            if (!ids.isEmpty()) {
                orphans.put(type, ids);
            }
        }
        return orphans;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public int purgeOrphans(UUID companyId, Map<ResourceType, List<UUID>> orphans) throws BaseException {
        if (companyId == null || orphans == null || orphans.isEmpty()) {
            return 0;
        }
        int purged = 0;
        for (Map.Entry<ResourceType, List<UUID>> entry : orphans.entrySet()) {
            List<UUID> ids = entry.getValue() == null ? List.of() : new ArrayList<>(entry.getValue());
            if (ids.isEmpty()) {
                continue;
            }
            grantService.deleteAllForResources(companyId, entry.getKey(), ids);
            purged += ids.size();
        }
        log.info("acl_action=ORPHAN_PURGE actorCompanyId={} action={}", companyId, "purged:" + purged);
        return purged;
    }
}
