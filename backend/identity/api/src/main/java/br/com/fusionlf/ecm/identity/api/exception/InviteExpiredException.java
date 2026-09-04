package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class InviteExpiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InviteExpiredException(String message) {
        super(message, HttpStatus.GONE);
    }

    public InviteExpiredException() {
        super("Invite token expired", HttpStatus.GONE);
    }
}
