package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import br.com.fusionlf.ecm.metadata.impl.repository.DocumentTypeUsageCountRepository;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

@Component
public class DocumentTypeUsageProviderImpl implements DocumentTypeUsageProvider {

    private final DocumentTypeUsageCountRepository countRepository;

    public DocumentTypeUsageProviderImpl(DocumentTypeUsageCountRepository countRepository) {
        this.countRepository = Objects.requireNonNull(countRepository, "countRepository must not be null");
    }

    @Override
    public long countDocumentsByType(UUID typeId) {
        UUID companyId = requireTenant(typeId);
        return companyId == null ? 0L : countRepository.countActiveDocuments(typeId, companyId);
    }

    @Override
    public long countAllDocumentsByType(UUID typeId) {
        UUID companyId = requireTenant(typeId);
        return companyId == null ? 0L : countRepository.countAllDocuments(typeId, companyId);
    }

    private UUID requireTenant(UUID typeId) {
        if (typeId == null) {
            return null;
        }
        return CompanyContext.getCurrentCompanyId();
    }
}
