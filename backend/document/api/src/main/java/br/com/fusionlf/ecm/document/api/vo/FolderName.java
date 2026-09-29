package br.com.fusionlf.ecm.document.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

public final class FolderName {

    private final String value;

    private FolderName(String value) {
        this.value = value;
    }

    public static FolderName of(String raw) {
        if (raw == null) {
            throw new DomainException("folder name is required");
        }
        String trimmed = raw.trim();
        if (trimmed.length() < 2 || trimmed.length() > 120) {
            throw new DomainException("folder name must be between 2 and 120 characters");
        }
        if (trimmed.contains("/") || trimmed.chars().anyMatch(Character::isISOControl)) {
            throw new DomainException("folder name must not contain '/' or control characters");
        }
        return new FolderName(trimmed);
    }

    public String value() {
        return value;
    }
}
