package br.com.fusionlf.ecm.organization.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

import java.io.Serial;
import java.io.Serializable;
import java.text.Normalizer;
import java.util.Objects;
import java.util.regex.Pattern;

public final class GroupCode implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final Pattern VALID = Pattern.compile("^[A-Z0-9_]{2,60}$");
    private static final Pattern SEPARATORS = Pattern.compile("[^A-Z0-9]+");

    private final String value;

    private GroupCode(String value) {
        this.value = value;
    }

    public static GroupCode of(String raw) {
        String normalized = normalize(raw);
        if (normalized == null || !VALID.matcher(normalized).matches()) {
            throw new DomainException("code must match ^[A-Z0-9_]{2,60}$ after UPPER_SNAKE normalization: " + raw);
        }
        return new GroupCode(normalized);
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String upper = stripped.toUpperCase();
        String snake = SEPARATORS.matcher(upper).replaceAll("_");
        snake = snake.replaceAll("^_+|_+$", "").replaceAll("_{2,}", "_");
        return snake;
    }

    public String value() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        GroupCode groupCode = (GroupCode) o;
        return Objects.equals(value, groupCode.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(value);
    }
}
