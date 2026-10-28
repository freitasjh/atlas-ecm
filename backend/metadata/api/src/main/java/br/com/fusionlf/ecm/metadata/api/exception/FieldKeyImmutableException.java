package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Divergencia entre o {@code key} do corpo e o {@code key} do path do {@code PUT}: falha de
 * forma do pedido ({@code 422}), nunca conflito de estado.
 */
public class FieldKeyImmutableException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public FieldKeyImmutableException() {
        super("FIELD_KEY_IMMUTABLE", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Override
    public String code() {
        return "FIELD_KEY_IMMUTABLE";
    }
}
