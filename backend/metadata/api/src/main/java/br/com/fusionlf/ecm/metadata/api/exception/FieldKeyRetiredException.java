package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class FieldKeyRetiredException extends BaseException implements CodedException {
    @Serial
    private static final long serialVersionUID = 1L;
    public FieldKeyRetiredException() {
        super("FIELD_KEY_RETIRED", HttpStatus.CONFLICT);
    }
    @Override
    public String code() { return "FIELD_KEY_RETIRED"; }
}
