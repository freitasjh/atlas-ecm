package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

public final class PasswordPolicy {

    private static final int MIN_LENGTH = 8;
    private static final int MAX_LENGTH = 128;

    private PasswordPolicy() {
    }

    public static void requireCompliant(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new DomainException("New password is required");
        }
        int length = rawPassword.length();
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw new DomainException("Password size must be 8..128");
        }
        boolean upper = false;
        boolean lower = false;
        boolean digit = false;
        boolean special = false;
        for (int i = 0; i < length; i++) {
            char c = rawPassword.charAt(i);
            if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                special = true;
            }
        }
        if (!upper || !lower || !digit || !special) {
            throw new DomainException("Password must contain upper, lower, digit and special characters");
        }
    }
}
