package br.com.fusionlf.ecm.identity.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Partial failure of the client-IP window (SPEC §6.4.1 step 6): generic 502
 * with code {@code ERASURE_IP_PARTIAL}. The tombstone is already committed and
 * the run is already {@code FAILED} with persisted progress when this is
 * thrown; the message carries no SQL/stack/PII detail.
 */
public class ErasureIpPartialException extends BaseException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long erasedSoFar;

    public ErasureIpPartialException(long erasedSoFar) {
        this("Erasure client IP window partially completed", erasedSoFar);
    }

    public ErasureIpPartialException(String message, long erasedSoFar) {
        super(message, HttpStatus.BAD_GATEWAY);
        this.erasedSoFar = erasedSoFar;
    }

    public long getErasedSoFar() {
        return erasedSoFar;
    }

    public String getCode() {
        return "ERASURE_IP_PARTIAL";
    }
}
