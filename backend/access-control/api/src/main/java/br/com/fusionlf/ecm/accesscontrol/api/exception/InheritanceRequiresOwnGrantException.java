package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class InheritanceRequiresOwnGrantException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InheritanceRequiresOwnGrantException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    public InheritanceRequiresOwnGrantException() {
        super("INHERITANCE_REQUIRES_OWN_GRANT", HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
