package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface UserService {

    User create(User user, String rawPassword) throws BaseException;

    User findById(UUID id) throws BaseException;

    User findByEmail(String email) throws BaseException;

    Page<User> findAll(String search, UserStatus status, Pageable pageable) throws BaseException;

    User update(UUID id, String name, String username) throws BaseException;

    void blockGlobal(UUID id, String reason) throws BaseException;

    void unblockGlobal(UUID id) throws BaseException;
}
