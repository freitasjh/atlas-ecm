package br.com.fusionlf.ecm.company.api.util;

import java.text.Normalizer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class SlugUtils {

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9-]{3,64}$");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
    private static final Pattern MULTIPLE_HYPHENS = Pattern.compile("-{2,}");
    private static final int MAX_ATTEMPTS = 10;
    private static final int MAX_LENGTH = 64;
    private static final int MIN_LENGTH = 3;

    private SlugUtils() {
    }

    public static String slugify(String tradeName) {
        if (tradeName == null || tradeName.isBlank()) {
            throw new IllegalArgumentException("tradeName must not be blank for slug generation");
        }
        String normalized = Normalizer.normalize(tradeName, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        String lower = normalized.toLowerCase();
        String hyphenated = NON_ALPHANUMERIC.matcher(lower).replaceAll("-");
        String collapsed = MULTIPLE_HYPHENS.matcher(hyphenated).replaceAll("-");
        String trimmed = collapsed.replaceAll("^-|-$", "");
        if (trimmed.length() > MAX_LENGTH) {
            trimmed = trimmed.substring(0, MAX_LENGTH).replaceAll("-$", "");
        }
        if (trimmed.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("Slug too short after normalization (min " + MIN_LENGTH + "): " + trimmed);
        }
        if (!SLUG_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Generated slug does not match pattern ^[a-z0-9-]{3,64}$: " + trimmed);
        }
        return trimmed;
    }

    public static boolean isValidSlug(String slug) {
        if (slug == null) {
            return false;
        }
        return SLUG_PATTERN.matcher(slug).matches();
    }

    public static String resolveUniqueSlug(String baseSlug, Predicate<String> existsFn) {
        if (baseSlug == null || baseSlug.isBlank()) {
            throw new IllegalArgumentException("baseSlug must not be blank");
        }
        if (existsFn == null) {
            throw new IllegalArgumentException("existsFn must not be null");
        }
        if (!existsFn.test(baseSlug)) {
            return baseSlug;
        }
        for (int i = 2; i <= MAX_ATTEMPTS; i++) {
            String candidate = baseSlug + "-" + i;
            if (candidate.length() > MAX_LENGTH) {
                int suffixLen = String.valueOf(i).length() + 1;
                String truncated = baseSlug.substring(0, MAX_LENGTH - suffixLen);
                truncated = truncated.replaceAll("-$", "");
                candidate = truncated + "-" + i;
            }
            if (!existsFn.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate unique slug after " + MAX_ATTEMPTS + " attempts for base: " + baseSlug);
    }

    public static String generateUniqueSlug(String tradeName, Predicate<String> existsFn) {
        String base = slugify(tradeName);
        return resolveUniqueSlug(base, existsFn);
    }
}
