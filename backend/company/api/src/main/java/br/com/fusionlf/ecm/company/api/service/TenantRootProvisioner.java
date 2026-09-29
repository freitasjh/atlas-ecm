package br.com.fusionlf.ecm.company.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

import java.util.UUID;

/**
 * BE-04 (bug {@code acl-seed-tenant-no-root}): consumer-driven port for the
 * physical tenant root ({@code folders.code = 'ROOT'}).
 *
 * <p>Declared by {@code company} because the consumer of the guarantee is the
 * tenant creation path ({@code CompanyService#create}), and implemented by the
 * component that already owns the root write (access-control seed package,
 * shared with {@code RootGrantSeeder}). The port exists so that no bounded
 * context needs to know the SQL, and so the {@code company} module keeps a
 * single dependency on {@code commons-api} and its own {@code api} module.</p>
 *
 * <p><strong>Contract.</strong></p>
 * <ul>
 *   <li>Idempotent: provisioning an already-provisioned tenant is a no-op
 *       (never duplicates the root, never throws for "already exists").</li>
 *   <li>Fail-closed: an infrastructure failure propagates, so the enclosing
 *       transaction rolls back and <em>no</em> tenant without a root is
 *       persisted.</li>
 *   <li>Root state is closed at creation ({@code inherit_permissions = FALSE},
 *       canonical path {@code /<rootId>/}) — the same state the root
 *       immutability decision ({@code RootClosed}) requires. This is
 *       <em>provisioning</em>, never runtime self-healing: it runs only from
 *       the tenant creation path, never on read.</li>
 *   <li>It grants no ACL. A grant needs a subject, and a tenant created
 *       through this port has no membership yet; the root MANAGE grant is
 *       written by {@code RootGrantSeeder} when the first tenant administrator
 *       exists (the onboarding path).</li>
 * </ul>
 */
public interface TenantRootProvisioner {

    /**
     * Ensures the tenant has exactly one closed physical root.
     *
     * @param companyId tenant that was just persisted in the current transaction
     * @return id of the tenant root
     * @throws BaseException when the root cannot be provisioned (fail-closed)
     */
    UUID provisionRoot(UUID companyId) throws BaseException;
}
