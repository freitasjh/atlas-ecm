package br.com.fusionlf.ecm.company.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.service.CrudService;
import br.com.fusionlf.ecm.company.api.domain.Company;

import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface CompanyService extends CrudService<Company> {

    List<Company> findAll() throws BaseException;

    Page<Company> findAll(Pageable pageable) throws BaseException;

    Company findById(UUID id) throws BaseException;

    Company findBySlug(String slug) throws BaseException;

    Company findByDocument(String document) throws BaseException;

    Company patchStatus(UUID id, CompanyStatus status, String reason) throws BaseException;

    Page<Company> findAll(CompanyFilter filter, Pageable pageable) throws BaseException;
}
