package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;

import java.io.Serial;

public class DocumentNotFoundException extends ObjectNotFoundException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DocumentNotFoundException(String message) {
        super(message);
    }
}
