package br.com.fusionlf.ecm.document.impl.filter;

import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterFieldNotSearchableException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterValueTypeMismatchException;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataFieldType;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * ADR-003 §3.5.2/§3.5.3: the single reader of the metadata allowlist on the filter path.
 *
 * <p>The field list comes from {@link DocumentTypeService#findById}, whose effective definition
 * already flattens inheritance and drops tombstones. Nothing is read from a repository here, and
 * nothing is concatenated into SQL: Jackson serializes the typed value as a JSON object that the
 * repository will bind as a parameter in BE-03.</p>
 */
@Component
public class MetadataPredicateResolver {

    private static final Logger log = LoggerFactory.getLogger(MetadataPredicateResolver.class);

    private final DocumentTypeService typeService;
    private final ObjectMapper objectMapper;

    public MetadataPredicateResolver(DocumentTypeService typeService) {
        this.typeService = Objects.requireNonNull(typeService, "typeService must not be null");
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Frozen signature (ADR-003 §3.5.4). Returns the containment predicate JSON, or raises a
     * uniform 404 / one of the two coded 422s. The submitted value is never logged or echoed.
     */
    public String resolve(UUID companyId, UUID documentTypeId, String fieldKey, String rawValue) {
        DocumentType type = loadScoped(companyId, documentTypeId);
        MetadataDefinition field = findEligible(type, fieldKey);
        Object typedValue = typeValue(field, rawValue);
        Object predicateValue = field.isMulti() ? List.of(typedValue) : typedValue;
        try {
            return objectMapper.writeValueAsString(Map.of(fieldKey, predicateValue));
        } catch (JsonProcessingException e) {
            // The key is regex-validated upstream and the values are scalar; this is a defect,
            // not a client error. No submitted value is included in the message.
            throw new IllegalStateException("Unable to serialize metadata predicate", e);
        }
    }

    private DocumentType loadScoped(UUID companyId, UUID documentTypeId) {
        DocumentType type;
        try {
            type = typeService.findById(documentTypeId);
        } catch (ObjectNotFoundException e) {
            throw notFound(documentTypeId);
        }
        if (companyId == null || type == null || !companyId.equals(type.getCompanyId())) {
            throw notFound(documentTypeId);
        }
        return type;
    }

    private ObjectNotFoundException notFound(UUID documentTypeId) {
        return new ObjectNotFoundException("Document type not found: " + documentTypeId);
    }

    private MetadataDefinition findEligible(DocumentType type, String fieldKey) {
        List<MetadataDefinition> fields = type.getFields() == null ? List.of() : type.getFields();
        for (MetadataDefinition candidate : fields) {
            if (candidate != null && fieldKey != null && fieldKey.equals(candidate.getKey())
                    && candidate.isSearchable() && candidate.getDeprecatedAt() == null) {
                return candidate;
            }
        }
        log.warn("metadata_filter_refusal code={} fieldKey={}",
                MetadataFilterFieldNotSearchableException.CODE, fieldKey);
        throw new MetadataFilterFieldNotSearchableException();
    }

    private Object typeValue(MetadataDefinition field, String rawValue) {
        if (rawValue == null) {
            throw valueMismatch(field.getKey());
        }
        MetadataFieldType fieldType = field.getFieldType();
        if (fieldType == null) {
            throw valueMismatch(field.getKey());
        }
        switch (fieldType) {
            case TEXT, ENUM:
                // lookup is TEXT: neither its UUID shape nor an ENUM's options are validated here.
                return rawValue;
            case NUMBER:
                try {
                    return new BigDecimal(rawValue);
                } catch (NumberFormatException e) {
                    throw valueMismatch(field.getKey());
                }
            case DATE:
                try {
                    return LocalDate.parse(rawValue).toString();
                } catch (DateTimeException e) {
                    throw valueMismatch(field.getKey());
                }
            case BOOLEAN:
                if ("true".equals(rawValue)) {
                    return Boolean.TRUE;
                }
                if ("false".equals(rawValue)) {
                    return Boolean.FALSE;
                }
                throw valueMismatch(field.getKey());
            default:
                throw valueMismatch(field.getKey());
        }
    }

    private MetadataFilterValueTypeMismatchException valueMismatch(String fieldKey) {
        log.warn("metadata_filter_refusal code={} fieldKey={}",
                MetadataFilterValueTypeMismatchException.CODE, fieldKey);
        return new MetadataFilterValueTypeMismatchException();
    }
}
