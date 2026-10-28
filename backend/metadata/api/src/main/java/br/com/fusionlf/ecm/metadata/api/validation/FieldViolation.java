package br.com.fusionlf.ecm.metadata.api.validation;

/**
 * Uma violacao de metadado: {@code campo} e o {@code field_key} da definicao e {@code motivo} e o
 * literal fechado de {@link MetadataViolationReason}. Nunca carrega o valor submetido.
 */
public record FieldViolation(String campo, MetadataViolationReason motivo) {
}
