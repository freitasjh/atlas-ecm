package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Tentativa de mudar estado imutavel do campo ({@code field_type}, {@code is_multi} ou
 * {@code lookup_type_id}): conflito com o estado atual ({@code 409}).
 */
public class FieldImmutableException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public FieldImmutableException() {
        super("FIELD_IMMUTABLE", HttpStatus.CONFLICT);
    }

    @Override
    public String code() {
        return "FIELD_IMMUTABLE";
    }
}
