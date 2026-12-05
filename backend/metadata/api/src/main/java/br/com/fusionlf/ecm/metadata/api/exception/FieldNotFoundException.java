package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Campo inexistente (ou ja retirado) em {@code removeField}. O codigo explicito permite que o
 * front trate somente este 404 como idempotente — um 404 de rota ou de tipo nao pode virar sucesso.
 */
public class FieldNotFoundException extends ObjectNotFoundException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "FIELD_NOT_FOUND";

    public FieldNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    @Override
    public String code() {
        return CODE;
    }
}
