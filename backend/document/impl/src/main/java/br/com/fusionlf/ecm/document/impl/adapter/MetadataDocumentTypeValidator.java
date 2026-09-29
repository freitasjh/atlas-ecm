package br.com.fusionlf.ecm.document.impl.adapter;

import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.MetadataInvalidException;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Component
public class MetadataDocumentTypeValidator implements DocumentTypeValidator {

    private final DocumentTypeService typeService;
    private final ObjectMapper objectMapper;

    public MetadataDocumentTypeValidator(DocumentTypeService typeService) {
        this.typeService = Objects.requireNonNull(typeService, "typeService must not be null");
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public void validate(UUID documentTypeId, String metadataJson, UUID companyId) {
        if (documentTypeId == null) {
            return;
        }
        DocumentType type;
        try {
            type = typeService.findById(documentTypeId);
        } catch (ObjectNotFoundException e) {
            throw new ObjectNotFoundException("Document type not found: " + documentTypeId);
        }
        if (!companyId.equals(type.getCompanyId())) {
            throw new ObjectNotFoundException("Document type not found: " + documentTypeId);
        }
        Map<String, Object> values = parse(metadataJson);
        List<MetadataDefinition> fields = type.getFields() == null ? List.of() : type.getFields();
        for (MetadataDefinition field : fields) {
            if (field.isRequired() && !values.containsKey(field.getKey())) {
                throw new MetadataInvalidException("METADATA_INVALID: required field missing: " + field.getKey());
            }
        }
    }

    private Map<String, Object> parse(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(metadataJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            throw new MetadataInvalidException("METADATA_INVALID: malformed metadata json");
        }
    }
}
