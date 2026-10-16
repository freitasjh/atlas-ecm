package br.com.fusionlf.ecm.commons.api.exceptions;

import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Fixed-window rate limit exceeded: {@code 429 RATE_LIMIT_EXCEEDED}.
 *
 * <p>Used by the collaborative root-folder creation guard (BE-20 / SEC-07): a member may create at
 * most {@code 30} first-level folders per minute. Machine coded so the client can back off instead
 * of retrying immediately.</p>
 */
public class RateLimitExceededException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String CODE = "RATE_LIMIT_EXCEEDED";

    public RateLimitExceededException() {
        super(CODE, HttpStatus.TOO_MANY_REQUESTS);
    }
}
