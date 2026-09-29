package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.CurrentUser;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;

import java.util.UUID;

public interface AuthService {

    LoginToken login(String email, String rawPassword, UUID companyId, String clientIp) throws BaseException;

    LoginToken changePassword(UUID userId, UUID companyId, String oldPassword, String newPassword,
                              String confirmPassword, String currentRawToken, String clientIp) throws BaseException;

    CurrentUser me(UUID userId, UUID companyId) throws BaseException;
}
