package br.com.fusionlf.ecm.identity.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.util.regex.Pattern;

/**
 * BCrypt wrapper VO — stores BCrypt 60-char hash, never raw password.
 * Validation ensures format; actual BCrypt work lives in impl.
 */
public record PasswordHash(String value) {

    private static final Pattern BCRYPT_PATTERN = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");
    private static final int BCRYPT_LENGTH = 60;

    public PasswordHash {
        if (value == null || value.isBlank()) {
            throw new DomainException("Password hash não pode ser vazio");
        }
        if (value.length() != BCRYPT_LENGTH || !BCRYPT_PATTERN.matcher(value).matches()) {
            throw new DomainException("Password hash BCrypt inválido");
        }
    }

    public static PasswordHash of(String value) {
        return new PasswordHash(value);
    }

    public static PasswordHash ofRawHash(String hash) {
        return new PasswordHash(hash);
    }

    @Override
    public String toString() {
        return "PasswordHash{***}";
    }
}
