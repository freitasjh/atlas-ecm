package br.com.fusionlf.ecm.accesscontrol.impl.listener;

import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.accesscontrol.impl.service.ProcessedEventStore;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Bug {@code acl-seed-tenant-no-root} (class (c), second half) — the ACL reaction to a
 * membership that just became an active tenant administrator.
 *
 * <p>A tenant created through {@code POST /internal/companies} is born with a physical root (BE-04)
 * but with <b>no member</b>, so no grant could be written at creation time. When the first
 * administrator arrived, nobody closed the root ACL and the Drive answered
 * {@code 503 ROOT_REPAIR_REQUIRED} ({@code noValidManage}) forever. This listener is the missing
 * step: it calls the existing {@link RootGrantSeeder}, which delegates to the single
 * {@code RootFolderWriter} — <b>no new root-creation path</b> is introduced, and the seeder itself
 * is already idempotent, audited ({@code grant_origin='ROOT_SEEDER'}, never
 * {@code MANUAL}) and fail-closed.</p>
 *
 * <p>Delivery is synchronous (plain {@code @EventListener}) and joins the publisher's
 * transaction: the membership, its role link, the {@code processed_event} row and the root ACL
 * commit together, so the Drive can never observe an administrator without its grant. A seeding
 * failure is logged and rethrown — the membership is rolled back rather than committed into a
 * permanently broken tenant. Logs carry ids only, no PII.</p>
 *
 * <p><b>The precondition is the producer's transaction, not this listener's.</b> That is why the
 * handler is {@link Propagation#MANDATORY} and not {@code REQUIRED}: {@code REQUIRED} would
 * <i>open</i> a transaction when there is none, and then the {@code processed_event} mark and the
 * ACL effect would commit while the membership that caused the event never did — split-brain, with
 * the mark claiming "processed" for a membership that does not exist, so a later correct delivery
 * would be skipped and the Drive would stay 503. {@code MANDATORY} fails loud and early instead of
 * opening that window; every current producer ({@code createDirect}, {@code createDirectMember},
 * {@code accept}, {@code update}) is transactional, so the production paths are unaffected.
 * Proven by {@code TenantAdminRootGrantTransactionIT}.</p>
 */
@Component
public class TenantAdminRootGrantListener {

    public static final String CONSUMER = "acl-root-bootstrap";

    private static final Logger log = LoggerFactory.getLogger(TenantAdminRootGrantListener.class);

    private final RootGrantSeeder rootGrantSeeder;
    private final ProcessedEventStore store;

    public TenantAdminRootGrantListener(RootGrantSeeder rootGrantSeeder, ProcessedEventStore store) {
        this.rootGrantSeeder = Objects.requireNonNull(rootGrantSeeder, "rootGrantSeeder must not be null");
        this.store = Objects.requireNonNull(store, "store must not be null");
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTenantAdminAssigned(TenantAdminAssigned event) {
        if (event == null || event.getCompanyId() == null || event.getCompanyUserId() == null) {
            log.warn("acl_action=TENANT_ADMIN_ASSIGNED action=malformed-event eventId={}",
                    event == null ? null : event.getEventId());
            return;
        }
        boolean firstDelivery = store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(),
                () -> rootGrantSeeder.seedRoot(event.getCompanyId(), event.getCompanyUserId()));
        if (!firstDelivery) {
            log.info("acl_action=TENANT_ADMIN_ASSIGNED companyId={} companyUserId={} action=already-processed",
                    event.getCompanyId(), event.getCompanyUserId());
            return;
        }
        log.info("acl_action=TENANT_ADMIN_ASSIGNED companyId={} companyUserId={} action=root-seeded",
                event.getCompanyId(), event.getCompanyUserId());
    }
}
