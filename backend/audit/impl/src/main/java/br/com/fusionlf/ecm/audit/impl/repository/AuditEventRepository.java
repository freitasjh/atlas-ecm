package br.com.fusionlf.ecm.audit.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.audit.impl.entity.AuditEventEntity;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository for the append-only trail. Extends the house
 * {@link AbstractRepository} for {@code save}/{@code flush}/{@code findById}/
 * {@code findAll}, but refuses every inherited mutator in code too (COV-002
 * review 🟡): the database itself rejects UPDATE/DELETE on {@code audit_event}
 * and these overrides make the intent unmissable at compile/review time.
 */
@Repository
public class AuditEventRepository extends AbstractRepository<AuditEventEntity, UUID> {

    private static UnsupportedOperationException appendOnly(String operation) {
        return new UnsupportedOperationException(
                "audit_event is append-only: " + operation + " is refused");
    }

    @Override
    public <S extends AuditEventEntity> S update(S entity) {
        throw appendOnly("update");
    }

    @Override
    public <S extends AuditEventEntity> Iterable<S> updateAll(Iterable<S> entities) {
        throw appendOnly("updateAll");
    }

    @Override
    public <S extends AuditEventEntity> S updateAndFlush(S entity) {
        throw appendOnly("updateAndFlush");
    }

    @Override
    public void deleteById(@NonNull UUID id) {
        throw appendOnly("deleteById");
    }

    @Override
    public void delete(@NonNull AuditEventEntity entity) {
        throw appendOnly("delete");
    }

    @Override
    public void deleteAllById(Iterable<? extends UUID> ids) {
        throw appendOnly("deleteAllById");
    }

    @Override
    public void deleteAll(Iterable<? extends AuditEventEntity> entities) {
        throw appendOnly("deleteAll(entities)");
    }

    @Override
    public void deleteAll() {
        throw appendOnly("deleteAll");
    }

    @Override
    public void restore(UUID id) {
        throw appendOnly("restore");
    }
}
