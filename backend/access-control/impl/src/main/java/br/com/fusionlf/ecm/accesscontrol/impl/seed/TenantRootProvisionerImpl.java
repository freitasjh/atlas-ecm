package br.com.fusionlf.ecm.accesscontrol.impl.seed;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * BE-04: provisions the physical tenant root as part of tenant creation, in the
 * caller's transaction, so that no tenant can be persisted without a root.
 *
 * <p>Root write is delegated to {@link RootFolderWriter} — the same statements used
 * by {@link RootGrantSeederImpl} — so there is exactly one root-creation path in
 * production code. No ACL grant is written here: a grant requires a subject, and a
 * tenant created by {@code CompanyService#create} has no membership yet. The root
 * MANAGE grant stays with {@code RootGrantSeeder}, which runs when the first tenant
 * administrator exists.</p>
 *
 * <p>Not a self-heal: this bean is called only from the tenant creation path,
 * never from a read, so the root-immutability decision (fail closed with
 * {@code ROOT_REPAIR_REQUIRED}) is untouched.</p>
 */
@Service
public class TenantRootProvisionerImpl implements TenantRootProvisioner {

    private static final Logger log = LoggerFactory.getLogger(TenantRootProvisionerImpl.class);

    private final RootFolderWriter rootFolderWriter;
    private final RootGrantSeeder rootGrantSeeder;

    public TenantRootProvisionerImpl(RootFolderWriter rootFolderWriter, RootGrantSeeder rootGrantSeeder) {
        this.rootFolderWriter = rootFolderWriter;
        this.rootGrantSeeder = rootGrantSeeder;
    }

    /**
     * REQUIRED: joins the tenant creation transaction, so company row + root are one
     * atomic unit. A standalone call would open its own transaction, which is why the
     * port is documented as belonging to the creation path (single production caller).
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public UUID provisionRoot(UUID companyId) throws BaseException {
        if (companyId == null) {
            throw new DomainException("Root provision requires companyId");
        }
        try {
            rootFolderWriter.insertRootIfAbsent(companyId, null);
            UUID rootId = rootFolderWriter.findRootId(companyId);
            rootFolderWriter.closeRoot(companyId, rootId);
            // BE-03 / ADR-024: the node-local EVERYONE WRITE baseline. It needs no subject, so it is
            // written here — a tenant born with a root but no membership still gets a usable root.
            rootGrantSeeder.seedRootBaseline(companyId, rootId);
            log.info("Tenant root provisioned companyId={} rootId={}", companyId, rootId);
            return rootId;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Tenant root provisioning failed companyId={}", companyId, e);
            throw new DomainException("Tenant root provisioning failed", e);
        }
    }
}
