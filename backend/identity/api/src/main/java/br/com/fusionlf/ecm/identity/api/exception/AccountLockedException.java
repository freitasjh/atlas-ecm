package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

public class AccountLockedException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long retryAfterSeconds;

    public AccountLockedException(long retryAfterSeconds) {
        super("Account locked due to too many failed attempts", HttpStatus.LOCKED);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public AccountLockedException(String message, long retryAfterSeconds) {
        super(message, HttpStatus.LOCKED);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
