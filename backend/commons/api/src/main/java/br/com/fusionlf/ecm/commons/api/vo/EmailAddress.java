package br.com.fusionlf.ecm.commons.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

public record EmailAddress(String value) {

    private static final String EMAIL_REGEX = "^[A-Za-z0-9+_.-]+@(.+)$";

    public EmailAddress {
        if (value == null || value.isBlank()) {
            throw new DomainException("E-mail não pode ser vazio");
        }
        if (!value.matches(EMAIL_REGEX)) {
            throw new DomainException("E-mail inválido: " + value);
        }
    }

    public static EmailAddress of(String value) {
        return new EmailAddress(value);
    }

    public static EmailAddress from(Email email) {
        return new EmailAddress(email.value());
    }

    @Override
    public String toString() {
        return value;
    }
}
