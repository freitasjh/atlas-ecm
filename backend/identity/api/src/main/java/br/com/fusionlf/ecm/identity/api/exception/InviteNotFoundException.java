package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class InviteNotFoundException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InviteNotFoundException(String message) {
        super(message, HttpStatus.NOT_FOUND);
    }

    public InviteNotFoundException() {
        super("Invite token not found", HttpStatus.NOT_FOUND);
    }
}
