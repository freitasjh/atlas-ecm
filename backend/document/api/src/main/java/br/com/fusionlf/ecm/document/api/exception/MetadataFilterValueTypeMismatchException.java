package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * ADR-003 §3.6: server-side typing failed. {@link #CODE} is both the message and the body code;
 * the raw value is deliberately absent so a rejection never echoes submitted data.
 */
public class MetadataFilterValueTypeMismatchException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "METADATA_VALUE_TYPE_MISMATCH";

    public MetadataFilterValueTypeMismatchException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
