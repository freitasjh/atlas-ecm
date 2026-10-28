package br.com.fusionlf.ecm.document.impl.adapter;

import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.document.api.exception.MetadataInvalidException;
import br.com.fusionlf.ecm.document.api.port.DocumentTypeValidator;
import br.com.fusionlf.ecm.metadata.api.domain.DocumentType;
import br.com.fusionlf.ecm.metadata.api.domain.MetadataDefinition;
import br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeService;
import br.com.fusionlf.ecm.metadata.api.validation.FieldViolation;
import br.com.fusionlf.ecm.metadata.api.validation.MetadataValueValidator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Unico ponto de entrada da validacao de valor de metadado (SPEC §3.6, §3.7; {@code RF-MR-10}).
 *
 * <p>Parseia o JSON ({@code null}/vazio equivale a {@code {}}), delega a
 * {@link MetadataValueValidator} e so lanca {@link MetadataInvalidException} quando a lista de
 * violacoes nao e vazia. JSON malformado e {@code 406} com {@code violations: []}: valor ilegivel
 * nao e erro de servidor.</p>
 *
 * <p>A assinatura da porta {@link DocumentTypeValidator} nao muda e nenhum quarto caminho de
 * validacao nasce fora dela ({@code INV-F1}). Uma carga de definicao por validacao
 * ({@code RNF-MR-01a}).</p>
 */
@Component
public class MetadataDocumentTypeValidator implements DocumentTypeValidator {

    private final DocumentTypeService typeService;
    private final MetadataLookupResolver lookupResolver;
    private final MetadataValueValidator valueValidator;
    private final ObjectMapper objectMapper;

    public MetadataDocumentTypeValidator(DocumentTypeService typeService,
                                         MetadataLookupResolver lookupResolver) {
        this.typeService = Objects.requireNonNull(typeService, "typeService must not be null");
        this.lookupResolver = Objects.requireNonNull(lookupResolver, "lookupResolver must not be null");
        this.valueValidator = new MetadataValueValidator();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public void validate(UUID documentTypeId, String metadataJson, UUID companyId) {
        if (documentTypeId == null) {
            return;
        }
        DocumentType type = loadScoped(documentTypeId, companyId);
        Map<String, Object> values = parse(metadataJson);
        List<MetadataDefinition> fields = type.getFields() == null ? List.of() : type.getFields();
        List<FieldViolation> violations = valueValidator.validate(fields, values, lookupResolver, companyId);
        if (!violations.isEmpty()) {
            throw new MetadataInvalidException(violations);
        }
    }

    /**
     * Leitura escopada do tipo: ausente e de outro tenant produzem o mesmo {@code 404}
     * (anti-oraculo, {@code S-3}).
     */
    private DocumentType loadScoped(UUID documentTypeId, UUID companyId) {
        DocumentType type;
        try {
            type = typeService.findById(documentTypeId);
        } catch (ObjectNotFoundException e) {
            throw new ObjectNotFoundException("Document type not found: " + documentTypeId);
        }
        if (companyId == null || !companyId.equals(type.getCompanyId())) {
            throw new ObjectNotFoundException("Document type not found: " + documentTypeId);
        }
        return type;
    }

    private Map<String, Object> parse(String metadataJson) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(metadataJson,
                    new TypeReference<Map<String, Object>>() {
                    });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            throw new MetadataInvalidException(List.of());
        }
    }
}
