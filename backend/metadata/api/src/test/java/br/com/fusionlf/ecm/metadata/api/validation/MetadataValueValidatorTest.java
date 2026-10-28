package br.com.fusionlf.ecm.metadata.api.validation;

import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MetadataValueValidatorTest {

    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID LOOKUP_TYPE_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final MetadataLookupResolver ALWAYS_FOUND = (target, type, company) -> true;

    private final MetadataValueValidator validator = new MetadataValueValidator();

    @Test
    @DisplayName("whenValidPayload_thenNoViolations")
    void whenValidPayload_thenNoViolations() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setRequired(true);
        cpf.setValueRules(Map.of("regex", "^[0-9]{11}$"));
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 1);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor, cpf),
                Map.of("CPF", "12345678901", "VALOR", 10),
                ALWAYS_FOUND,
                COMPANY_ID);

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("whenRequiredMissingAndBelowMin_thenOrderFollowsOrdinalAndKey")
    void whenRequiredMissingAndBelowMin_thenOrderFollowsOrdinalAndKey() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setRequired(true);
        cpf.setValueRules(Map.of("regex", "^[0-9]{11}$"));
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 1);
        valor.setValueRules(Map.of("min", 10));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("VALOR", 5);
        values.put("CPF", null);

        List<FieldViolation> violations = validator.validate(List.of(valor, cpf), values, ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(
                new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING),
                new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenRequiredMissing_thenRequiredMissing")
    void whenRequiredMissing_thenRequiredMissing() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setRequired(true);

        List<FieldViolation> violations = validator.validate(List.of(cpf), Map.of(), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING));
    }

    @Test
    @DisplayName("whenMultiFieldReceivesScalar_thenShapeInvalid")
    void whenMultiFieldReceivesScalar_thenShapeInvalid() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));

        List<FieldViolation> violations = validator.validate(
                List.of(tags), Map.of("TAGS", "a"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("TAGS", MetadataViolationReason.SHAPE_INVALID));
    }

    @Test
    @DisplayName("whenSimpleFieldReceivesArray_thenShapeInvalid")
    void whenSimpleFieldReceivesArray_thenShapeInvalid() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);

        List<FieldViolation> violations = validator.validate(
                List.of(cpf), Map.of("CPF", List.of("a", "b")), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("CPF", MetadataViolationReason.SHAPE_INVALID));
    }

    @Test
    @DisplayName("whenBooleanFieldReceivesString_thenTypeMismatch")
    void whenBooleanFieldReceivesString_thenTypeMismatch() {
        MetadataDefinition ativo = field("ATIVO", MetadataFieldType.BOOLEAN, 0);

        List<FieldViolation> violations = validator.validate(
                List.of(ativo), Map.of("ATIVO", "sim"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("ATIVO", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenNumberFieldReceivesText_thenTypeMismatch")
    void whenNumberFieldReceivesText_thenTypeMismatch() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", "10"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenLookupTargetNotResolvable_thenLookupNotFound")
    void whenLookupTargetNotResolvable_thenLookupNotFound() {
        MetadataDefinition alvo = lookup(field("ALVO", MetadataFieldType.TEXT, 0));
        UUID target = UUID.randomUUID();
        MetadataLookupResolver denied = (documentId, typeId, companyId) -> false;

        List<FieldViolation> violations = validator.validate(
                List.of(alvo), Map.of("ALVO", target.toString()), denied, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("ALVO", MetadataViolationReason.LOOKUP_NOT_FOUND));
    }

    @Test
    @DisplayName("whenTextValueDoesNotMatchRegex_thenRegexMismatch")
    void whenTextValueDoesNotMatchRegex_thenRegexMismatch() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setValueRules(Map.of("regex", "^[0-9]{11}$"));

        List<FieldViolation> violations = validator.validate(
                List.of(cpf), Map.of("CPF", "1234567890123"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("CPF", MetadataViolationReason.REGEX_MISMATCH));
    }

    @Test
    @DisplayName("whenNumberBelowMin_thenBelowMin")
    void whenNumberBelowMin_thenBelowMin() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", 9), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNumberAboveMax_thenAboveMax")
    void whenNumberAboveMax_thenAboveMax() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("max", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", 11), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.ABOVE_MAX));
    }

    @Test
    @DisplayName("whenDateBelowMin_thenBelowMin")
    void whenDateBelowMin_thenBelowMin() {
        MetadataDefinition emissao = field("EMISSAO", MetadataFieldType.DATE, 0);
        emissao.setValueRules(Map.of("min", "2020-01-01"));

        List<FieldViolation> violations = validator.validate(
                List.of(emissao), Map.of("EMISSAO", "2019-12-31"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("EMISSAO", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNullValueAndRequired_thenRequiredMissing")
    void whenNullValueAndRequired_thenRequiredMissing() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setRequired(true);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("CPF", null);

        List<FieldViolation> violations = validator.validate(List.of(cpf), values, ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("CPF", MetadataViolationReason.REQUIRED_MISSING));
    }

    @Test
    @DisplayName("whenNullValueAndOptional_thenIgnored")
    void whenNullValueAndOptional_thenIgnored() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("CPF", null);

        List<FieldViolation> violations = validator.validate(List.of(cpf), values, ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("whenKeyOutsideSchema_thenIgnored")
    void whenKeyOutsideSchema_thenIgnored() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);

        List<FieldViolation> violations = validator.validate(
                List.of(cpf), Map.of("EXTRA", "x", "CPF", "123"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("whenEmptyMultiOptional_thenValid")
    void whenEmptyMultiOptional_thenValid() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));

        List<FieldViolation> violations = validator.validate(
                List.of(tags), Map.of("TAGS", List.of()), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("whenEmptyMultiRequired_thenRequiredMissing")
    void whenEmptyMultiRequired_thenRequiredMissing() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));
        tags.setRequired(true);

        List<FieldViolation> violations = validator.validate(
                List.of(tags), Map.of("TAGS", List.of()), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("TAGS", MetadataViolationReason.REQUIRED_MISSING));
    }

    @Test
    @DisplayName("whenNumberIsInfinite_thenTypeMismatch")
    void whenNumberIsInfinite_thenTypeMismatch() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", Double.POSITIVE_INFINITY), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenNumberIsNegativeInfinity_thenTypeMismatch")
    void whenNumberIsNegativeInfinity_thenTypeMismatch() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("max", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", Double.NEGATIVE_INFINITY), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenNumberIsNaN_thenTypeMismatch")
    void whenNumberIsNaN_thenTypeMismatch() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", Float.NaN), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenPayloadCarries1e999_thenTypeMismatchInsteadOfServerError")
    void whenPayloadCarries1e999_thenTypeMismatchInsteadOfServerError() throws Exception {
        Map<?, ?> payload = new ObjectMapper().readValue("{\"VALOR\":1e999}", Map.class);
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", payload.get("VALOR")), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.TYPE_MISMATCH));
    }

    @Test
    @DisplayName("whenNumberIsSubnormal_thenComparedWithoutServerError")
    void whenNumberIsSubnormal_thenComparedWithoutServerError() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", Double.MIN_VALUE), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNumberUnderflowsToZero_thenComparedWithoutServerError")
    void whenNumberUnderflowsToZero_thenComparedWithoutServerError() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", Double.parseDouble("1e-999")), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNumberIsNegativeZero_thenComparedWithoutServerError")
    void whenNumberIsNegativeZero_thenComparedWithoutServerError() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", -0.0d), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNumberBoundIsNotNumeric_thenFailsClosedAsBelowMin")
    void whenNumberBoundIsNotNumeric_thenFailsClosedAsBelowMin() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("min", "10"));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", 3), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenNumberBoundIsNotNumericOnMax_thenFailsClosedAsAboveMax")
    void whenNumberBoundIsNotNumericOnMax_thenFailsClosedAsAboveMax() {
        MetadataDefinition valor = field("VALOR", MetadataFieldType.NUMBER, 0);
        valor.setValueRules(Map.of("max", "10"));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", 3), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.ABOVE_MAX));
    }

    @Test
    @DisplayName("whenDateBoundIsNotADate_thenFailsClosedAsBelowMin")
    void whenDateBoundIsNotADate_thenFailsClosedAsBelowMin() {
        MetadataDefinition emissao = field("EMISSAO", MetadataFieldType.DATE, 0);
        emissao.setValueRules(Map.of("min", "nao-e-data"));

        List<FieldViolation> violations = validator.validate(
                List.of(emissao), Map.of("EMISSAO", "2026-01-01"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("EMISSAO", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenValuesInReverseOrder_thenViolationsFollowDefinitionOrder")
    void whenValuesInReverseOrder_thenViolationsFollowDefinitionOrder() {
        MetadataDefinition b = field("BBB", MetadataFieldType.NUMBER, 1);
        b.setValueRules(Map.of("min", 10));
        MetadataDefinition a = field("AAA", MetadataFieldType.NUMBER, 0);
        a.setValueRules(Map.of("min", 10));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("BBB", 1);
        values.put("AAA", 2);

        List<FieldViolation> violations = validator.validate(List.of(b, a), values, ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(
                new FieldViolation("AAA", MetadataViolationReason.BELOW_MIN),
                new FieldViolation("BBB", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenSameOrdinal_thenOrderedByFieldKey")
    void whenSameOrdinal_thenOrderedByFieldKey() {
        MetadataDefinition zzz = field("ZZZ", MetadataFieldType.NUMBER, 3);
        zzz.setValueRules(Map.of("min", 10));
        MetadataDefinition aaa = field("AAA", MetadataFieldType.NUMBER, 3);
        aaa.setValueRules(Map.of("min", 10));

        List<FieldViolation> violations = validator.validate(
                List.of(zzz, aaa), Map.of("ZZZ", 1, "AAA", 1), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).extracting(FieldViolation::campo).containsExactly("AAA", "ZZZ");
    }

    @Test
    @DisplayName("whenRegexOnMulti_thenAppliedToEachElement")
    void whenRegexOnMulti_thenAppliedToEachElement() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));
        tags.setValueRules(Map.of("regex", "^[a-z]+$"));

        List<FieldViolation> violations = validator.validate(
                List.of(tags), Map.of("TAGS", List.of("abc", "ABC")), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("TAGS", MetadataViolationReason.REGEX_MISMATCH));
    }

    @Test
    @DisplayName("whenThreeElementsWithSameRegex_thenSingleCompilation")
    void whenThreeElementsWithSameRegex_thenSingleCompilation() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));
        tags.setValueRules(Map.of("regex", "^[a-z]+$"));
        AtomicInteger compilations = new AtomicInteger();

        validator.validate(List.of(tags),
                Map.of("TAGS", List.of("a", "aa", "aaa")), ALWAYS_FOUND, COMPANY_ID, compilations);

        assertThat(compilations).hasValue(1);
    }

    @Test
    @DisplayName("whenTwoValidationsWithSameRegex_thenCounterIsPerCall")
    void whenTwoValidationsWithSameRegex_thenCounterIsPerCall() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));
        tags.setValueRules(Map.of("regex", "^[a-z]+$"));
        Map<String, Object> values = Map.of("TAGS", List.of("a", "aa", "aaa"));
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();

        validator.validate(List.of(tags), values, ALWAYS_FOUND, COMPANY_ID, first);
        validator.validate(List.of(tags), values, ALWAYS_FOUND, COMPANY_ID, second);

        assertThat(first).hasValue(1);
        assertThat(second).hasValue(1);
    }

    @Test
    @DisplayName("whenMultiRequiredMissing_thenRequiredMissing")
    void whenMultiRequiredMissing_thenRequiredMissing() {
        MetadataDefinition tags = multi(field("TAGS", MetadataFieldType.TEXT, 0));
        tags.setRequired(true);

        List<FieldViolation> violations = validator.validate(List.of(tags), Map.of(), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("TAGS", MetadataViolationReason.REQUIRED_MISSING));
    }

    @Test
    @DisplayName("whenShapeAndTypeBothBroken_thenShapeInvalidWins")
    void whenShapeAndTypeBothBroken_thenShapeInvalidWins() {
        MetadataDefinition valor = multi(field("VALOR", MetadataFieldType.NUMBER, 0));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", "texto"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.SHAPE_INVALID));
    }

    @Test
    @DisplayName("whenTypeAndLookupBothBroken_thenTypeMismatchWinsAndPortIsNotCalled")
    void whenTypeAndLookupBothBroken_thenTypeMismatchWinsAndPortIsNotCalled() {
        MetadataDefinition alvo = lookup(field("ALVO", MetadataFieldType.TEXT, 0));
        AtomicInteger calls = new AtomicInteger();
        MetadataLookupResolver counting = (documentId, typeId, companyId) -> {
            calls.incrementAndGet();
            return false;
        };

        List<FieldViolation> violations = validator.validate(
                List.of(alvo), Map.of("ALVO", "nao-e-uuid"), counting, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("ALVO", MetadataViolationReason.TYPE_MISMATCH));
        assertThat(calls).hasValue(0);
    }

    @Test
    @DisplayName("whenLookupAndRegexBothSet_thenLookupNotFoundWins_syntheticOutOfContractState")
    void whenLookupAndRegexBothSet_thenLookupNotFoundWins() {
        // Estado sintetico e inalcancavel por API: §3.3 proibe regex em campo com lookup_type_id,
        // logo o par LOOKUP_NOT_FOUND x REGEX_MISMATCH nao existe no caminho real. O caso fixa a
        // ordem do validador caso a validacao de definicao regrida (R-09); nao e cobertura de produto.
        MetadataDefinition alvo = lookup(field("ALVO", MetadataFieldType.TEXT, 0));
        alvo.setValueRules(Map.of("regex", "^[0-9]+$"));
        MetadataLookupResolver denied = (documentId, typeId, companyId) -> false;

        List<FieldViolation> violations = validator.validate(
                List.of(alvo), Map.of("ALVO", UUID.randomUUID().toString()), denied, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("ALVO", MetadataViolationReason.LOOKUP_NOT_FOUND));
    }

    @Test
    @DisplayName("whenRegexAndBelowMinBothSet_thenRegexMismatchWins_syntheticOutOfContractState")
    void whenRegexAndBelowMinBothSet_thenRegexMismatchWins() {
        // Estado sintetico e inalcancavel por API: §3.3 so admite regex em TEXT (sem lookup) e
        // min/max em NUMBER/DATE, logo o par REGEX_MISMATCH x BELOW_MIN nao existe no caminho
        // real. O caso fixa a ordem do validador se a validacao de definicao regredir (R-09).
        MetadataDefinition emissao = field("EMISSAO", MetadataFieldType.DATE, 0);
        emissao.setValueRules(Map.of("regex", "^2020-.*$", "min", "2020-01-01"));

        List<FieldViolation> violations = validator.validate(
                List.of(emissao), Map.of("EMISSAO", "2019-05-05"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("EMISSAO", MetadataViolationReason.REGEX_MISMATCH));
    }

    @Test
    @DisplayName("whenBelowMinAndAboveMaxBothBroken_thenBelowMinWinsWithSingleViolation")
    void whenBelowMinAndAboveMaxBothBroken_thenBelowMinWinsWithSingleViolation() {
        MetadataDefinition valor = multi(field("VALOR", MetadataFieldType.NUMBER, 0));
        valor.setValueRules(Map.of("min", 10, "max", 50));

        List<FieldViolation> violations = validator.validate(
                List.of(valor), Map.of("VALOR", List.of(3, 100)), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).containsExactly(new FieldViolation("VALOR", MetadataViolationReason.BELOW_MIN));
    }

    @Test
    @DisplayName("whenFieldViolatesSeveralRules_thenAtMostOneViolationPerField")
    void whenFieldViolatesSeveralRules_thenAtMostOneViolationPerField() {
        MetadataDefinition cpf = field("CPF", MetadataFieldType.TEXT, 0);
        cpf.setRequired(true);
        cpf.setValueRules(Map.of("regex", "^[0-9]{11}$"));

        List<FieldViolation> violations = validator.validate(
                List.of(cpf), Map.of("CPF", "abc"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).hasSize(1);
    }

    @Test
    @DisplayName("whenDefinitionsEmpty_thenNoViolations")
    void whenDefinitionsEmpty_thenNoViolations() {
        List<FieldViolation> violations = validator.validate(
                new ArrayList<>(), Map.of("QUALQUER", "valor"), ALWAYS_FOUND, COMPANY_ID);

        assertThat(violations).isEmpty();
    }

    private static MetadataDefinition field(String key, MetadataFieldType type, int ordinal) {
        MetadataDefinition definition = new MetadataDefinition();
        definition.setKey(key);
        definition.setLabel(key);
        definition.setFieldType(type);
        definition.setOrdinal(ordinal);
        return definition;
    }

    private static MetadataDefinition multi(MetadataDefinition definition) {
        definition.setMulti(true);
        return definition;
    }

    private static MetadataDefinition lookup(MetadataDefinition definition) {
        definition.setLookupTypeId(LOOKUP_TYPE_ID);
        return definition;
    }
}
