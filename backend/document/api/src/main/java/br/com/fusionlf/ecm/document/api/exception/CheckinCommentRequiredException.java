package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class CheckinCommentRequiredException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public CheckinCommentRequiredException() {
        super("DOCUMENT_CHECKIN_COMMENT_REQUIRED", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Override
    public String code() {
        return "DOCUMENT_CHECKIN_COMMENT_REQUIRED";
    }
}
