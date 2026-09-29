package br.com.fusionlf.ecm.organization.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupFilter;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

public interface GroupService {

    Group create(Group group) throws BaseException;

    Group update(UUID id, Group group) throws BaseException;

    Group findById(UUID id) throws BaseException;

    /**
     * B8.1-fix (Y-1): tenant-scoped group lookup used by the ACL anti-oracle. Same contract as
     * {@code CompanyUserService#findByIdAndCompanyId} - absence is an empty {@code Optional} rather
     * than an exception, no ambient tenant context is consulted, and an infrastructure failure
     * propagates unchanged instead of being wrapped in a {@code BaseException} that would be
     * indistinguishable from a domain answer.
     */
    Optional<Group> findByIdAndCompany(UUID id, UUID companyId) throws BaseException;

    Page<Group> filter(GroupFilter filter, Pageable pageable) throws BaseException;

    Group patchStatus(UUID id, GroupStatus status) throws BaseException;

    void delete(UUID id, boolean force) throws BaseException;

    Page<Group> groupsByUser(UUID companyUserId, Pageable pageable) throws BaseException;
}
