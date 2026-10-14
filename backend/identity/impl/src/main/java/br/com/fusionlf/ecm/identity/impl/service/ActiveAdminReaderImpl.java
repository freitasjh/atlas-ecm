package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.ActiveAdminReader;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserRoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.RoleEntity;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.RoleRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The single implementation of the canonical "active administrator" predicate:
 * {@code cu.status == ACTIVE AND u.globalStatus == ACTIVE AND roleCodes contains COMPANY_ADMIN}
 * (trim, case-exact).
 *
 * <p>Read-only: {@code SUPPORTS/readOnly}, no event is published, nothing is written, and there
 * is no dependency on {@code access-control}. No existing consumer is migrated by this class;
 * every legacy count keeps its current semantics until its own SPEC migrates it.</p>
 */
@Service
public class ActiveAdminReaderImpl implements ActiveAdminReader {

    private final CompanyUserRepository companyUserRepository;
    private final UserRepository userRepository;
    private final CompanyUserRoleRepository companyUserRoleRepository;
    private final RoleRepository roleRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ActiveAdminReaderImpl(CompanyUserRepository companyUserRepository,
                                 UserRepository userRepository,
                                 CompanyUserRoleRepository companyUserRoleRepository,
                                 RoleRepository roleRepository) {
        this.companyUserRepository = companyUserRepository;
        this.userRepository = userRepository;
        this.companyUserRoleRepository = companyUserRoleRepository;
        this.roleRepository = roleRepository;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isActiveAdmin(UUID companyUserId) {
        if (companyUserId == null) {
            return false;
        }
        Optional<CompanyUserEntity> membership = companyUserRepository.findById(companyUserId);
        if (membership.isEmpty() || membership.get().getUserId() == null) {
            return false;
        }
        Optional<UserEntity> user = userRepository.findById(membership.get().getUserId());
        if (user.isEmpty()) {
            return false;
        }
        return ActiveAdminReader.matches(membership.get().getStatus(), user.get().getGlobalStatus(),
                resolveRoleCodes(companyUserId));
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public long countActiveAdmins(UUID companyId) {
        if (companyId == null) {
            return 0L;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(DISTINCT cu.id) FROM CompanyUserRoleEntity l, CompanyUserEntity cu, "
                                + "UserEntity u, RoleEntity r "
                                + "WHERE l.companyUserId = cu.id AND l.roleId = r.id AND cu.userId = u.id "
                                + "AND cu.companyId = :companyId AND cu.status = :cuActive "
                                + "AND u.globalStatus = :uActive "
                                + "AND TRIM(BOTH FROM r.code) = :adminRole",
                        Long.class)
                .setParameter("companyId", companyId)
                .setParameter("cuActive", CompanyUserStatus.ACTIVE)
                .setParameter("uActive", UserStatus.ACTIVE)
                .setParameter("adminRole", ActiveAdminReader.COMPANY_ADMIN_ROLE)
                .getSingleResult();
        return count == null ? 0L : count;
    }

    private List<String> resolveRoleCodes(UUID companyUserId) {
        List<UUID> roleIds = companyUserRoleRepository.findByCompanyUserId(companyUserId).stream()
                .map(CompanyUserRoleEntity::getRoleId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleRepository.findByIds(roleIds).stream()
                .map(RoleEntity::getCode)
                .toList();
    }
}
