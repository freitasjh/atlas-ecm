package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class RoleRepository extends AbstractRepository<RoleEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<RoleEntity> findByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT r FROM RoleEntity r WHERE r.id IN :ids", RoleEntity.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<RoleEntity> findByCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        try {
            RoleEntity entity = entityManager.createQuery(
                            "SELECT r FROM RoleEntity r WHERE r.code = :code", RoleEntity.class)
                    .setParameter("code", code)
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }
}
