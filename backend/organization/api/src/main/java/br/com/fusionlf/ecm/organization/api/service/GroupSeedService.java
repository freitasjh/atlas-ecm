package br.com.fusionlf.ecm.organization.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.organization.api.domain.Group;

public interface GroupSeedService {

    Group ensureSystemGroup() throws BaseException;
}
