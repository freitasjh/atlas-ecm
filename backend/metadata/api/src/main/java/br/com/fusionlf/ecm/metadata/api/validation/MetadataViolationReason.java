package br.com.fusionlf.ecm.metadata.api.validation;

public enum MetadataViolationReason {
    REQUIRED_MISSING,
    SHAPE_INVALID,
    TYPE_MISMATCH,
    LOOKUP_NOT_FOUND,
    REGEX_MISMATCH,
    BELOW_MIN,
    ABOVE_MAX
}
