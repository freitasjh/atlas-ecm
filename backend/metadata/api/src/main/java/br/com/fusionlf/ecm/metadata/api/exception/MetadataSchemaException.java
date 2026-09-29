package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class MetadataSchemaException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public MetadataSchemaException(String message) {
        super(message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
