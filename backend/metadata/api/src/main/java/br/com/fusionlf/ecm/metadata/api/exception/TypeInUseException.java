package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.CountedConflict;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TypeInUseException extends BaseException implements CountedConflict, CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "TYPE_IN_USE";

    private final long documentCount;

    public TypeInUseException(String message, long documentCount) {
        super(message, HttpStatus.CONFLICT);
        this.documentCount = documentCount;
    }

    public long getDocumentCount() {
        return documentCount;
    }

    @Override
    public String countField() {
        return "documentCount";
    }

    @Override
    public long countValue() {
        return documentCount;
    }

    @Override
    public String code() {
        return CODE;
    }
}
