package br.com.fusionlf.ecm.accesscontrol.api.domain;

/**
 * Canonical resource type of an ACL node (SPEC §4.2 - the enum is
 * {@code ResourceType}; {@code NodeResourceType} must not be used).
 */
public enum ResourceType {
    FOLDER,
    DOCUMENT
}
