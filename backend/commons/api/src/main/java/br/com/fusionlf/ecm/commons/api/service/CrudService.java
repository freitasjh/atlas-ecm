package br.com.fusionlf.ecm.commons.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;

public interface CrudService<T> {

    T create(T entity) throws BaseException;

    T update(T entity) throws BaseException;

    T delete(T entity) throws BaseException;
}
