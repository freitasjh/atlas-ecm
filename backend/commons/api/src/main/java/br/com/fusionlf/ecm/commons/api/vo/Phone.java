package br.com.fusionlf.ecm.commons.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.regex.Pattern;

public record Phone(@JsonValue String value) {

    // Validação básica para telefones brasileiros (com ou sem máscara)
    private static final String PHONE_REGEX = "^\\+?[1-9][0-9]{7,14}$";
    private static final Pattern PATTERN = Pattern.compile(PHONE_REGEX);

    public Phone {
        if (value == null || value.isBlank()) {
            throw new DomainException("Telefone não pode ser vazio");
        }
        
        String cleanValue = value.replaceAll("[^0-9+]", "");
        if (!PATTERN.matcher(cleanValue).matches()) {
            throw new DomainException("Telefone inválido: " + value);
        }
    }

    @JsonCreator
    public static Phone of(String value) {
        return new Phone(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
