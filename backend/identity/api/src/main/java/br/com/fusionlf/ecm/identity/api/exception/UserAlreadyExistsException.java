package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class UserAlreadyExistsException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public UserAlreadyExistsException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public UserAlreadyExistsException(String email, String companyId) {
        super("User already exists: email=" + email + " companyId=" + companyId, HttpStatus.CONFLICT);
    }
}
