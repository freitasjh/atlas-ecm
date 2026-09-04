package br.com.fusionlf.ecm.identity.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;

import java.util.List;
import java.util.UUID;

public interface AuthService {

    LoginToken login(String email, String rawPassword, UUID companyId, String clientIp) throws BaseException;
}
