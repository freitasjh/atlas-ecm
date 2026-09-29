package br.com.fusionlf.ecm.metadata.impl.service;

import br.com.fusionlf.ecm.metadata.api.service.DocumentTypeUsageProvider;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class NoopDocumentTypeUsageProvider implements DocumentTypeUsageProvider {

    @Override
    public long countDocumentsByType(UUID typeId) {
        return 0;
    }
}
