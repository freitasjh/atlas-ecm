package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.io.Serial;

public class TypeImmutableFieldException extends DomainException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TypeImmutableFieldException(String message) {
        super(message);
    }
}
