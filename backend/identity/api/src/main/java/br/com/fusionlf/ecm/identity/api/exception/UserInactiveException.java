package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class UserInactiveException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public UserInactiveException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public UserInactiveException() {
        super("USER_INACTIVE: membership is not active", HttpStatus.FORBIDDEN);
    }

    public String getCode() {
        return "USER_INACTIVE";
    }
}
