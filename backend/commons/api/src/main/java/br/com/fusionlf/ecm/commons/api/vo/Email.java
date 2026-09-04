package br.com.fusionlf.ecm.commons.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.regex.Pattern;

public record Email(@JsonValue String value) {

    private static final String EMAIL_REGEX = "^[A-Za-z0-9+_.-]+@(.+)$";
    private static final Pattern PATTERN = Pattern.compile(EMAIL_REGEX);

    public Email {
        if (value == null || value.isBlank()) {
            throw new DomainException("E-mail não pode ser vazio");
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new DomainException("E-mail inválido: " + value);
        }
    }

    @JsonCreator
    public static Email of(String value) {
        return new Email(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
