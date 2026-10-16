package br.com.fusionlf.ecm.document.impl.listener;

import br.com.fusionlf.ecm.document.impl.service.DocumentProcessedEventStore;
import br.com.fusionlf.ecm.document.impl.service.PersonalFolderProvisioner;
import br.com.fusionlf.ecm.identity.api.events.TenantMembershipActivated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * BE-08 — the document reaction to a membership that just became ACTIVE (ADR-022 rev.3, RF-03).
 *
 * <p>{@code identity} announces the activation; this listener materialises "Meus Documentos" in the
 * <b>same transaction</b>, so no ACTIVE member is ever born without a personal area (INV-B1-3) and a
 * provisioning failure rolls the membership back (fail-closed) instead of leaving a broken Drive.</p>
 *
 * <p><b>The precondition is the producer's transaction, not this listener's.</b> The handler is
 * {@link Propagation#MANDATORY} and not {@code REQUIRED}: {@code REQUIRED} would <i>open</i> a
 * transaction when there is none, and then the {@code processed_event} marker and the folder would
 * commit while the membership that caused the event never did — split-brain, with the marker
 * claiming "processed" for a membership that does not exist, so a later correct delivery would be
 * skipped. {@code MANDATORY} fails loud and early instead. Every producer
 * ({@code createDirect}, {@code createDirectMember}, {@code accept}, {@code update},
 * {@code unblock}, {@code TenantAdminRecoveryServiceImpl.nominate}) is transactional.</p>
 */
@Component
public class TenantMembershipActivatedPersonalFolderListener {

    public static final String CONSUMER = "document-personal-folder";

    private static final Logger log = LoggerFactory.getLogger(TenantMembershipActivatedPersonalFolderListener.class);

    private final PersonalFolderProvisioner provisioner;
    private final DocumentProcessedEventStore store;

    public TenantMembershipActivatedPersonalFolderListener(PersonalFolderProvisioner provisioner,
                                                           DocumentProcessedEventStore store) {
        this.provisioner = Objects.requireNonNull(provisioner, "provisioner must not be null");
        this.store = Objects.requireNonNull(store, "store must not be null");
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTenantMembershipActivated(TenantMembershipActivated event) {
        if (event == null || event.getCompanyId() == null || event.getCompanyUserId() == null) {
            log.warn("personal_folder_action=MEMBERSHIP_ACTIVATED action=malformed-event eventId={}",
                    event == null ? null : event.getEventId());
            return;
        }
        boolean firstDelivery = store.processOnce(CONSUMER, event.idempotencyKey(), event.getEventId(),
                () -> provisioner.provision(event.getCompanyId(), event.getCompanyUserId()));
        if (!firstDelivery) {
            log.info("personal_folder_action=MEMBERSHIP_ACTIVATED companyId={} companyUserId={} "
                            + "action=already-processed",
                    event.getCompanyId(), event.getCompanyUserId());
            return;
        }
        log.info("personal_folder_action=MEMBERSHIP_ACTIVATED companyId={} companyUserId={} "
                        + "action=folder-provisioned",
                event.getCompanyId(), event.getCompanyUserId());
    }
}
