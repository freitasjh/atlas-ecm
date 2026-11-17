package br.com.fusionlf.ecm.metadata.api.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public record SchemaSnapshot(
        Integer schemaVersion,
        UUID documentTypeId,
        UUID parentTypeId,
        String capturedAt,
        List<SchemaFieldSnapshot> fields) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}