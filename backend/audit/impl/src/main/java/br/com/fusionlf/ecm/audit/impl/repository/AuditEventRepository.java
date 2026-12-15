package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository for the append-only trail. Extends the house
 * {@link AbstractRepository}; this wave exposes only the inherited
 * {@code save}/{@code findById}/{@code findAll} surface — audit-specific
 * queries belong to the ADR-002 recorder/query. Mutating helpers inherited
 * from the base class are never called by the audit module: the database
 * itself rejects UPDATE/DELETE on {@code audit_event} (ADR-001 §3.3).
 */
@Repository
public class AuditEventRepository extends AbstractRepository<AuditEventEntity, UUID> {
}
