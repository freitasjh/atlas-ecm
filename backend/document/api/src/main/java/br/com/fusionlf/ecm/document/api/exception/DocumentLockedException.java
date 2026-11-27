package br.com.fusionlf.ecm.document.api.exception;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import org.springframework.http.HttpStatus;

import java.io.Serial;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class DocumentLockedException extends BaseException implements CodedException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID holderCompanyUserId;

    public DocumentLockedException(UUID holderCompanyUserId) {
        super("DOCUMENT_LOCKED", HttpStatus.CONFLICT);
        this.holderCompanyUserId = Objects.requireNonNull(holderCompanyUserId, "holderCompanyUserId");
    }

    @Override
    public String code() {
        return "DOCUMENT_LOCKED";
    }

    @Override
    public Map<String, Object> extraBody() {
        return Map.of("holderCompanyUserId", holderCompanyUserId);
    }
}
