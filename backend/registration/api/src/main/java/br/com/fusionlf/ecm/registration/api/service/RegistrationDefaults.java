package br.com.fusionlf.ecm.registration.api.service;

public final class RegistrationDefaults {

    public static final String DEFAULT_TIMEZONE = "America/Sao_Paulo";
    public static final String DEFAULT_LOCALE = "pt_BR";

    private RegistrationDefaults() {
    }

    public static String normalizeTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return DEFAULT_TIMEZONE;
        }
        return timezone.trim();
    }

    public static String normalizeLocale(String locale) {
        if (locale == null || locale.isBlank()) {
            return DEFAULT_LOCALE;
        }
        return locale.trim();
    }
}
