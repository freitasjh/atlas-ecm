package br.com.fusionlf.ecm.identity.impl.repository;

import br.com.fusionlf.atlas.ecm.impl.repository.AbstractRepository;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class UserRepository extends AbstractRepository<UserEntity, UUID> {

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UserEntity> findByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(
                        "SELECT u FROM UserEntity u WHERE u.id IN :ids", UserEntity.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByEmailLower(String email) {
        if (email == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(u) FROM UserEntity u WHERE LOWER(u.email) = :email", Long.class)
                .setParameter("email", email.toLowerCase())
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByEmailLower(String email) {
        if (email == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE LOWER(u.email) = :email", UserEntity.class)
                    .setParameter("email", email.toLowerCase())
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean existsByUsernameLower(String username) {
        if (username == null) {
            return false;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(u) FROM UserEntity u WHERE LOWER(u.username) = :username", Long.class)
                .setParameter("username", username.toLowerCase())
                .getSingleResult();
        return count != null && count > 0;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByUsername(String username) {
        if (username == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE u.username = :username", UserEntity.class)
                    .setParameter("username", username)
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UserEntity> findByUsernameLower(String username) {
        if (username == null) {
            return Optional.empty();
        }
        try {
            UserEntity entity = entityManager.createQuery(
                            "SELECT u FROM UserEntity u WHERE LOWER(u.username) = :username", UserEntity.class)
                    .setParameter("username", username.toLowerCase())
                    .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (jakarta.persistence.NoResultException e) {
            return Optional.empty();
        }
    }
}
