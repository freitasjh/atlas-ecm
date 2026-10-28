package br.com.fusionlf.ecm.metadata.impl.validation;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataSchemaException;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataRegexGuard;
import br.com.fusionlf.ecm.metadata.api.vo.FieldKey;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Semantica de definicao do campo ({@code 422} {@link MetadataSchemaException}).
 *
 * <p>O que o DTO ja decide na borda ({@code 400}) nao e repetido como contrato de cliente: aqui
 * ficam apenas as regras que o DTO nao consegue expressar — {@code value_rules}, {@code ordinal},
 * {@code group_key} e {@code lookup_type_id} (SPEC §3.6.1, {@code C5}). Violacao de {@code CHECK}
 * que atinja o banco depois disto e <strong>bug</strong>, nunca erro de cliente
 * ({@code INV-E9}).</p>
 */
public final class MetadataSchemaValidator {

    static final int VALUE_RULES_MAX_BYTES = 4096;
    static final int VALUE_RULES_MAX_KEYS = 4;
    static final int REGEX_MAX_LENGTH = 200;
    static final int DEFAULT_ARRAY_MAX_LENGTH = 100;
    static final int DEFAULT_STRING_MAX_LENGTH = 1000;
    static final int ORDINAL_MAX = 1_000_000;

    static final Set<String> VALUE_RULE_KEYS = Set.of("default", "regex", "min", "max");

    private static final Pattern GROUP_KEY = Pattern.compile("^[A-Z0-9_]{2,60}$");
    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private static final ObjectMapper JSON = new ObjectMapper();

    private MetadataSchemaValidator() {
    }

    public static void validateTypeName(String name) {
        if (name == null || name.isBlank() || name.trim().length() < 2 || name.trim().length() > 120) {
            throw new DomainException("name size 2..120 is required");
        }
    }

    public static void validateTypeDescription(String description) {
        if (description != null && description.length() > 500) {
            throw new DomainException("description max 500");
        }
    }

    public static String validateFieldKey(String raw) {
        try {
            return FieldKey.of(raw).value();
        } catch (DomainException e) {
            throw new MetadataSchemaException(e.getMessage());
        }
    }

    public static void validateField(MetadataDefinition field) {
        if (field == null) {
            throw new MetadataSchemaException("field definition is required");
        }
        validateFieldKey(field.getKey());
        if (field.getLabel() == null || field.getLabel().isBlank()
                || field.getLabel().trim().length() < 2 || field.getLabel().trim().length() > 120) {
            throw new MetadataSchemaException("field label size 2..120 is required");
        }
        if (field.getFieldType() == null) {
            throw new MetadataSchemaException("field type is required (TEXT, NUMBER, DATE, ENUM, BOOLEAN)");
        }
        boolean hasOptions = field.getOptions() != null && !field.getOptions().isBlank();
        if (field.getFieldType() == MetadataFieldType.ENUM && !hasOptions) {
            throw new MetadataSchemaException("ENUM field requires non-blank options");
        }
        if (field.getFieldType() != MetadataFieldType.ENUM && hasOptions) {
            throw new MetadataSchemaException("options are only allowed for ENUM fields");
        }
        validateOrdinal(field.getOrdinal());
        validateGroupKey(field.getGroupKey());
        validateLookup(field);
        validateValueRules(field);
    }

    private static void validateOrdinal(int ordinal) {
        if (ordinal < 0 || ordinal > ORDINAL_MAX) {
            throw new MetadataSchemaException("ordinal must be between 0 and " + ORDINAL_MAX);
        }
    }

    private static void validateGroupKey(String groupKey) {
        if (groupKey != null && !GROUP_KEY.matcher(groupKey).matches()) {
            throw new MetadataSchemaException("group key must match ^[A-Z0-9_]{2,60}$");
        }
    }

    private static void validateLookup(MetadataDefinition field) {
        if (field.getLookupTypeId() != null && field.getFieldType() != MetadataFieldType.TEXT) {
            throw new MetadataSchemaException("lookup is only allowed for TEXT fields");
        }
    }

    private static void validateValueRules(MetadataDefinition field) {
        Map<String, Object> rules = effectiveRules(field);
        validateRuleKeys(rules);
        validateRuleDepth(rules);
        validateRuleSize(rules);
        validateRegex(field, rules.get("regex"));
        validateBounds(field, rules.get("min"), rules.get("max"));
        validateDefault(field, rules.get("default"));
    }

    /**
     * {@code null} como valor de chave equivale a chave ausente (SPEC §3.3): a regra nao existe,
     * logo nao e validada nem contada no teto de bytes.
     */
    private static Map<String, Object> effectiveRules(MetadataDefinition field) {
        Map<String, Object> declared = field.getValueRules();
        Map<String, Object> effective = new LinkedHashMap<>();
        if (declared == null) {
            return effective;
        }
        declared.forEach((key, value) -> {
            if (key != null && value != null) {
                effective.put(key, value);
            }
        });
        return effective;
    }

    private static void validateRuleKeys(Map<String, Object> rules) {
        if (rules.size() > VALUE_RULES_MAX_KEYS) {
            throw new MetadataSchemaException("value rules accept at most " + VALUE_RULES_MAX_KEYS + " keys");
        }
        for (String key : rules.keySet()) {
            if (!VALUE_RULE_KEYS.contains(key)) {
                throw new MetadataSchemaException("value rules key is not allowed");
            }
        }
    }

    private static void validateRuleDepth(Map<String, Object> rules) {
        for (Object value : rules.values()) {
            if (value instanceof Map<?, ?>) {
                throw new MetadataSchemaException("value rules depth is one");
            }
        }
    }

    private static void validateRuleSize(Map<String, Object> rules) {
        byte[] serialized;
        try {
            serialized = JSON.writeValueAsBytes(rules);
        } catch (JsonProcessingException e) {
            throw new MetadataSchemaException("value rules are not a JSON object");
        }
        if (serialized.length > VALUE_RULES_MAX_BYTES) {
            throw new MetadataSchemaException("value rules exceed " + VALUE_RULES_MAX_BYTES + " bytes");
        }
    }

    private static void validateRegex(MetadataDefinition field, Object rawRegex) {
        if (rawRegex == null) {
            return;
        }
        if (!(rawRegex instanceof String regex)) {
            throw new MetadataSchemaException("value rule regex must be a string");
        }
        if (field.getFieldType() != MetadataFieldType.TEXT) {
            throw new MetadataSchemaException("value rule regex is only allowed for TEXT fields");
        }
        if (field.getLookupTypeId() != null) {
            throw new MetadataSchemaException("value rule regex is not allowed with lookup");
        }
        String trimmed = regex.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (trimmed.length() > REGEX_MAX_LENGTH) {
            throw new MetadataSchemaException("value rule regex must be at most " + REGEX_MAX_LENGTH + " chars");
        }
        if (MetadataRegexGuard.reject(trimmed)) {
            throw new MetadataSchemaException("value rule regex is rejected by the anti-ReDoS guard");
        }
    }

    private static void validateBounds(MetadataDefinition field, Object min, Object max) {
        if (min == null && max == null) {
            return;
        }
        MetadataFieldType type = field.getFieldType();
        if (type != MetadataFieldType.NUMBER && type != MetadataFieldType.DATE) {
            throw new MetadataSchemaException("value rule min/max is only allowed for NUMBER or DATE fields");
        }
        if (min != null) {
            validateBound(type, min);
        }
        if (max != null) {
            validateBound(type, max);
        }
        if (min != null && max != null && compareBounds(type, min, max) > 0) {
            throw new MetadataSchemaException("value rule min must not be greater than max");
        }
    }

    private static void validateBound(MetadataFieldType type, Object bound) {
        if (type == MetadataFieldType.NUMBER) {
            if (!(bound instanceof Number number)) {
                throw new MetadataSchemaException("value rule min/max must be a number for NUMBER fields");
            }
            if (!isFinite(number)) {
                throw new MetadataSchemaException("value rule min/max must be finite");
            }
            return;
        }
        if (!(bound instanceof String text) || !ISO_DATE.matcher(text).matches()) {
            throw new MetadataSchemaException("value rule min/max must be a YYYY-MM-DD date for DATE fields");
        }
    }

    private static int compareBounds(MetadataFieldType type, Object min, Object max) {
        if (type == MetadataFieldType.NUMBER) {
            return Double.compare(((Number) min).doubleValue(), ((Number) max).doubleValue());
        }
        return ((String) min).compareTo((String) max);
    }

    private static boolean isFinite(Number number) {
        if (number instanceof Double value) {
            return Double.isFinite(value);
        }
        if (number instanceof Float value) {
            return Float.isFinite(value);
        }
        return true;
    }

    private static void validateDefault(MetadataDefinition field, Object defined) {
        if (defined == null) {
            return;
        }
        if (field.isMulti()) {
            if (!(defined instanceof List<?> values)) {
                throw new MetadataSchemaException("value rule default must be an array for multi fields");
            }
            if (values.size() > DEFAULT_ARRAY_MAX_LENGTH) {
                throw new MetadataSchemaException(
                        "value rule default array must have at most " + DEFAULT_ARRAY_MAX_LENGTH + " elements");
            }
            for (Object value : values) {
                validateDefaultElement(field.getFieldType(), value);
            }
            return;
        }
        if (defined instanceof List<?>) {
            throw new MetadataSchemaException("value rule default must be a scalar for simple fields");
        }
        validateDefaultElement(field.getFieldType(), defined);
    }

    private static void validateDefaultElement(MetadataFieldType type, Object value) {
        switch (type) {
            case TEXT, ENUM -> validateDefaultString(value, false);
            case DATE -> validateDefaultString(value, true);
            case NUMBER -> {
                if (!(value instanceof Number number) || !isFinite(number)) {
                    throw new MetadataSchemaException("value rule default must be a finite number for NUMBER fields");
                }
            }
            case BOOLEAN -> {
                if (!(value instanceof Boolean)) {
                    throw new MetadataSchemaException("value rule default must be a JSON boolean for BOOLEAN fields");
                }
            }
        }
    }

    private static void validateDefaultString(Object value, boolean date) {
        if (!(value instanceof String text)) {
            throw new MetadataSchemaException("value rule default must be a string for " + (date ? "DATE" : "TEXT/ENUM")
                    + " fields");
        }
        if (text.length() > DEFAULT_STRING_MAX_LENGTH) {
            throw new MetadataSchemaException(
                    "value rule default string must have at most " + DEFAULT_STRING_MAX_LENGTH + " chars");
        }
        if (date && !ISO_DATE.matcher(text).matches()) {
            throw new MetadataSchemaException("value rule default must be a YYYY-MM-DD date for DATE fields");
        }
    }
}
