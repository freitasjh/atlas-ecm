package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * ADR-003 §3.6: one refusal for all three indistinguishable causes (unknown key,
 * {@code searchable=false}, tombstone). The stable code is the message; no submitted value is
 * carried in either, so a caller cannot probe the tenant's schema through the error body.
 */
public class MetadataFilterFieldNotSearchableException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "METADATA_FIELD_NOT_SEARCHABLE";

    public MetadataFilterFieldNotSearchableException() {
        super(CODE, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}
