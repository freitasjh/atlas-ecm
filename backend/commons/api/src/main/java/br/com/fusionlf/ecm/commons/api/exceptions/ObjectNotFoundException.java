package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

public class ObjectNotFoundException extends BaseException{

    @Serial
    private static final long serialVersionUID = 1307242913769277756L;

    public ObjectNotFoundException() {
    }

    public ObjectNotFoundException(String message) {
        super(message);
    }

    /**
     * Explicit status. Without it the class relies on {@code GlobalExceptionHandler} mapping
     * {@code instanceof ObjectNotFoundException} to {@code 404}, which means the status of a
     * refusal lives in a handler far from the code that raises it — and an anti-oracle refusal
     * whose status is inferred is a refusal that can drift. A caller that raises this with a
     * status states the answer where the answer is decided.
     */
    public ObjectNotFoundException(String message, HttpStatus status) {
        super(message, status);
    }

    public ObjectNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
