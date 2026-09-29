package br.com.fusionlf.ecm.accesscontrol.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class NodeAccessDeniedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public NodeAccessDeniedException() {
        super("Access denied", HttpStatus.FORBIDDEN);
    }

    public NodeAccessDeniedException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }
}
