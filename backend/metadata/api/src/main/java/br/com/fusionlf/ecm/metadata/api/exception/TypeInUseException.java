package br.com.fusionlf.ecm.metadata.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CountedConflict;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class TypeInUseException extends BaseException implements CountedConflict {

    @Serial
    private static final long serialVersionUID = 1L;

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
}
