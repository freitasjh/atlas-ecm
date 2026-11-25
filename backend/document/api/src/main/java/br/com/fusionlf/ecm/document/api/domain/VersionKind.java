package br.com.fusionlf.ecm.document.api.domain;

/**
 * Semantic kind of a document version. This is data about the version, never an identity: the
 * dense {@code version_number} remains the immutable key and the MAJOR.MINOR label is derived.
 */
public enum VersionKind {
    MINOR,
    MAJOR
}
