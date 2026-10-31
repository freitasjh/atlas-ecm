package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class SchemaOverrideTypeChangeException extends BaseException implements CodedException {
    @Serial
    private static final long serialVersionUID = 1L;
    public SchemaOverrideTypeChangeException() {
        super("SCHEMA_OVERRIDE_TYPE_CHANGE", HttpStatus.UNPROCESSABLE_ENTITY);
    }
    @Override
    public String code() { return "SCHEMA_OVERRIDE_TYPE_CHANGE"; }
}
