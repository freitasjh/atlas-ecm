package br.com.fusionlf.ecm.document.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

public final class DocumentTitle {

    private final String value;

    private DocumentTitle(String value) {
        this.value = value;
    }

    public static DocumentTitle of(String raw) {
        if (raw == null || raw.trim().length() < 2 || raw.trim().length() > 200) {
            throw new DomainException("title must be between 2 and 200 characters");
        }
        return new DocumentTitle(raw.trim());
    }

    public String value() {
        return value;
    }
}
