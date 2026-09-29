package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.service.GrantRevisionAdvancer;
import br.com.fusionlf.ecm.accesscontrol.impl.repository.AclGrantRevisionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Persistent tenant-scoped grant revision hook (B7.2, ADR-017).
 *
 * <p>Renamed from {@code DeferredGrantRevisionAdvancer}, the B7.1 no-op placeholder: the name is
 * wrong once the counter exists. The call site never moved — {@code
 * PermissionApplicationServiceImpl} already invokes {@code advance(companyId)} from inside the
 * audit-and-mutation transaction, and B7.2 only replaced the no-op body with the real counter. So
 * the audit operation, the child events, the grants and {@code acl_grant_revision} still commit or
 * roll back as one unit — a rolled back grant mutation leaves the revision untouched, which is
 * what makes the snapshot contract sound rather than merely documented.</p>
 *
 * <p>The revision is derived from the tenant alone. No client input, DTO field or request header
 * reaches it, and {@link #advance} ignores everything but the company id it is given.</p>
 */
@Component
public class PersistentGrantRevisionAdvancer implements GrantRevisionAdvancer {

    private final AclGrantRevisionRepository revisionRepository;

    public PersistentGrantRevisionAdvancer(AclGrantRevisionRepository revisionRepository) {
        this.revisionRepository = Objects.requireNonNull(revisionRepository,
                "revisionRepository must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void advance(UUID companyId) {
        revisionRepository.advance(companyId);
    }
}
