package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class SchemaDepthExceededException extends BaseException implements CodedException {
    @Serial
    private static final long serialVersionUID = 1L;
    public SchemaDepthExceededException() {
        super("SCHEMA_DEPTH_EXCEEDED", HttpStatus.UNPROCESSABLE_ENTITY);
    }
    @Override
    public String code() { return "SCHEMA_DEPTH_EXCEEDED"; }
}
