package br.com.fusionlf.ecm.organization.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class GroupImmutableFieldException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public GroupImmutableFieldException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }
}
