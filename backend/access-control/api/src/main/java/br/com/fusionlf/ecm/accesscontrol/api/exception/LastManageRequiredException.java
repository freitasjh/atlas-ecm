package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class LastManageRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LastManageRequiredException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public LastManageRequiredException() {
        super("LAST_MANAGE_REQUIRED", HttpStatus.CONFLICT);
    }
}
