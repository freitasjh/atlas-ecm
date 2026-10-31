package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TypeHasChildrenException extends BaseException implements CodedException {
    @Serial
    private static final long serialVersionUID = 1L;
    public TypeHasChildrenException() {
        super("TYPE_HAS_CHILDREN", HttpStatus.CONFLICT);
    }
    @Override
    public String code() { return "TYPE_HAS_CHILDREN"; }
}
