package br.com.fusionlf.ecm.metadata.api.validation;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Validador puro de valor de metadado: sem Spring, sem JPA e sem I/O alem da porta
 * {@link MetadataLookupResolver}.
 *
 * <p>Sem estado de instancia: o cache de {@link Pattern} e o contador de compilacoes sao locais a
 * cada chamada de {@link #validate}, de modo que a instancia pode ser compartilhada entre threads.</p>
 *
 * <p>Precedencia congelada (a primeira que falha vence, no maximo uma violacao por campo):
 * {@code REQUIRED_MISSING} → {@code SHAPE_INVALID} → {@code TYPE_MISMATCH} →
 * {@code LOOKUP_NOT_FOUND} → {@code REGEX_MISMATCH} → {@code BELOW_MIN} → {@code ABOVE_MAX}.
 * A lista de saida segue {@code (ordinal, field_key)} da definicao, nunca a ordem das chaves do
 * JSON recebido. {@code null} equivale a chave ausente e chave fora do schema e aceita e
 * ignorada. Lista vazia em {@code multi} satisfaz apenas campo nao obrigatorio; em campo
 * obrigatorio e {@code REQUIRED_MISSING}.</p>
 */
public class MetadataValueValidator {

    public List<FieldViolation> validate(List<MetadataDefinition> defs,
                                         Map<String, Object> values,
                                         MetadataLookupResolver lookup,
                                         UUID companyId) {
        return validate(defs, values, lookup, companyId, new AtomicInteger());
    }

    /**
     * Variante que expoe o contador de compilacoes da chamada (observabilidade de teste). O
     * contador nasce zerado em cada invocacao; nenhuma chamada le ou escreve estado da instancia.
     */
    List<FieldViolation> validate(List<MetadataDefinition> defs,
                                  Map<String, Object> values,
                                  MetadataLookupResolver lookup,
                                  UUID companyId,
                                  AtomicInteger compilationCount) {
        if (defs == null || defs.isEmpty()) {
            return List.of();
        }
        Map<String, Object> safeValues = values == null ? Map.of() : values;
        Map<String, Pattern> patterns = new HashMap<>();
        List<FieldViolation> violations = new ArrayList<>();
        for (MetadataDefinition definition : ordered(defs)) {
            MetadataViolationReason reason =
                    firstReason(definition, safeValues, lookup, companyId, patterns, compilationCount);
            if (reason != null) {
                violations.add(new FieldViolation(definition.getKey(), reason));
            }
        }
        return List.copyOf(violations);
    }

    private static List<MetadataDefinition> ordered(List<MetadataDefinition> defs) {
        List<MetadataDefinition> copy = new ArrayList<>(defs);
        copy.sort(Comparator.comparingInt(MetadataDefinition::getOrdinal)
                .thenComparing(MetadataDefinition::getKey, Comparator.nullsFirst(Comparator.naturalOrder())));
        return copy;
    }

    private MetadataViolationReason firstReason(MetadataDefinition definition,
                                                Map<String, Object> values,
                                                MetadataLookupResolver lookup,
                                                UUID companyId,
                                                Map<String, Pattern> patterns,
                                                AtomicInteger compilationCount) {
        Object value = values.get(definition.getKey());
        if (value == null) {
            return definition.isRequired() ? MetadataViolationReason.REQUIRED_MISSING : null;
        }
        List<?> elements;
        if (definition.isMulti()) {
            if (!(value instanceof List<?> list)) {
                return MetadataViolationReason.SHAPE_INVALID;
            }
            if (list.isEmpty() && definition.isRequired()) {
                return MetadataViolationReason.REQUIRED_MISSING;
            }
            elements = list;
        } else {
            if (value instanceof List<?>) {
                return MetadataViolationReason.SHAPE_INVALID;
            }
            elements = List.of(value);
        }
        if (!allTyped(definition, elements)) {
            return MetadataViolationReason.TYPE_MISMATCH;
        }
        if (definition.getLookupTypeId() != null && !allResolvable(definition, elements, lookup, companyId)) {
            return MetadataViolationReason.LOOKUP_NOT_FOUND;
        }
        if (!allMatchRegex(definition, elements, patterns, compilationCount)) {
            return MetadataViolationReason.REGEX_MISMATCH;
        }
        if (!allAtLeastMin(definition, elements)) {
            return MetadataViolationReason.BELOW_MIN;
        }
        if (!allAtMostMax(definition, elements)) {
            return MetadataViolationReason.ABOVE_MAX;
        }
        return null;
    }

    private static boolean allTyped(MetadataDefinition definition, List<?> elements) {
        for (Object element : elements) {
            if (!typed(definition, element)) {
                return false;
            }
        }
        return true;
    }

    private static boolean typed(MetadataDefinition definition, Object element) {
        if (element == null) {
            return false;
        }
        if (definition.getLookupTypeId() != null) {
            return element instanceof String text && isUuid(text);
        }
        MetadataFieldType type = definition.getFieldType();
        if (type == null) {
            return false;
        }
        return switch (type) {
            case TEXT, ENUM -> element instanceof String;
            case NUMBER -> element instanceof Number number && isFinite(number);
            case BOOLEAN -> element instanceof Boolean;
            case DATE -> element instanceof String text && isDate(text);
        };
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

    private static boolean allResolvable(MetadataDefinition definition,
                                         List<?> elements,
                                         MetadataLookupResolver lookup,
                                         UUID companyId) {
        for (Object element : elements) {
            UUID target = UUID.fromString((String) element);
            if (!lookup.canReference(target, definition.getLookupTypeId(), companyId)) {
                return false;
            }
        }
        return true;
    }

    private static boolean allMatchRegex(MetadataDefinition definition,
                                         List<?> elements,
                                         Map<String, Pattern> patterns,
                                         AtomicInteger compilationCount) {
        Object rule = definition.getValueRules().get("regex");
        if (!(rule instanceof String expression)) {
            return true;
        }
        Pattern pattern = compile(expression, patterns, compilationCount);
        for (Object element : elements) {
            if (element instanceof String text && !pattern.matcher(text).matches()) {
                return false;
            }
        }
        return true;
    }

    private static Pattern compile(String expression, Map<String, Pattern> patterns, AtomicInteger compilationCount) {
        Pattern cached = patterns.get(expression);
        if (cached != null) {
            return cached;
        }
        Pattern compiled = Pattern.compile(expression);
        compilationCount.incrementAndGet();
        patterns.put(expression, compiled);
        return compiled;
    }

    private static boolean allAtLeastMin(MetadataDefinition definition, List<?> elements) {
        Object min = definition.getValueRules().get("min");
        return allWithinBound(definition, elements, min, true);
    }

    private static boolean allAtMostMax(MetadataDefinition definition, List<?> elements) {
        Object max = definition.getValueRules().get("max");
        return allWithinBound(definition, elements, max, false);
    }

    /**
     * {@code min}/{@code max} so existem para {@code NUMBER}/{@code DATE} (§3.3); nos demais tipos
     * o limite nao se aplica. Em {@code NUMBER}/{@code DATE}, limite ou valor nao comparavel
     * (tipo inesperado na definicao ou numero nao finito) conta como violacao: fail-closed.
     */
    private static boolean allWithinBound(MetadataDefinition definition,
                                          List<?> elements,
                                          Object bound,
                                          boolean lowerBound) {
        if (bound == null) {
            return true;
        }
        MetadataFieldType type = definition.getFieldType();
        if (type != MetadataFieldType.NUMBER && type != MetadataFieldType.DATE) {
            return true;
        }
        for (Object element : elements) {
            Integer comparison = compare(type, element, bound);
            if (comparison == null) {
                return false;
            }
            if (lowerBound ? comparison < 0 : comparison > 0) {
                return false;
            }
        }
        return true;
    }

    private static Integer compare(MetadataFieldType type, Object element, Object bound) {
        if (type == MetadataFieldType.NUMBER) {
            if (!(element instanceof Number number) || !(bound instanceof Number limit)) {
                return null;
            }
            if (!isFinite(number) || !isFinite(limit)) {
                return null;
            }
            try {
                return decimal(number).compareTo(decimal(limit));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (type == MetadataFieldType.DATE) {
            if (!(element instanceof String text) || !(bound instanceof String limit)) {
                return null;
            }
            try {
                return LocalDate.parse(text).compareTo(LocalDate.parse(limit));
            } catch (DateTimeParseException e) {
                return null;
            }
        }
        return null;
    }

    private static BigDecimal decimal(Number number) {
        return new BigDecimal(number.toString());
    }

    private static boolean isUuid(String text) {
        try {
            UUID.fromString(text);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isDate(String text) {
        try {
            LocalDate.parse(text);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
