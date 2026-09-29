package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class LastCompanyAdminRequiredException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LastCompanyAdminRequiredException() {
        super("LAST_COMPANY_ADMIN_REQUIRED", HttpStatus.CONFLICT);
    }

    public LastCompanyAdminRequiredException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
