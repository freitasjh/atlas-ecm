package br.com.fusionlf.ecm.document.fake;

import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.DocumentStatus;
import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public final class DocumentFake {

    private DocumentFake() {
    }

    public static UUID companyId() {
        return UUID.fromString("33333333-3333-3333-3333-333333333333");
    }

    public static byte[] pdfBytes() {
        byte[] head = new byte[]{'%', 'P', 'D', 'F', '-', '1', '.', '4', '\n'};
        byte[] body = new byte[128];
        for (int i = 0; i < body.length; i++) {
            body[i] = (byte) ('a' + (i % 26));
        }
        byte[] full = new byte[head.length + body.length];
        System.arraycopy(head, 0, full, 0, head.length);
        System.arraycopy(body, 0, full, head.length, body.length);
        return full;
    }

    public static Document fake() {
        Document doc = new Document();
        doc.setId(UUID.randomUUID());
        doc.setCompanyId(companyId());
        doc.setParentFolderId(UUID.randomUUID());
        doc.setTitle("Contrato Social");
        doc.setDescription("Contrato de teste");
        doc.setStatus(DocumentStatus.DRAFT);
        doc.setCreatedBy(UUID.randomUUID());
        doc.setCreatedAt(LocalDateTime.now());
        return doc;
    }

    public static DocumentEntity fakeEntity() {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId());
        entity.setParentFolderId(UUID.randomUUID());
        entity.setTitle("Contrato Social");
        entity.setDescription("Contrato de teste");
        entity.setStatus(DocumentStatus.DRAFT);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static DocumentVersion fakeVersion(UUID documentId, int number, String hash) {
        DocumentVersion version = new DocumentVersion();
        version.setId(UUID.randomUUID());
        version.setDocumentId(documentId);
        version.setVersionNumber(number);
        version.setContentHash(hash);
        version.setSizeBytes(137L);
        version.setMimeType("application/pdf");
        version.setStorageKey(companyId() + "/ab/" + hash);
        version.setMetadataJson("{}");
        version.setCreatedBy(UUID.randomUUID());
        version.setCreatedAt(LocalDateTime.now());
        return version;
    }

    public static DocumentVersionEntity fakeVersionEntity(UUID documentId, int number, String hash) {
        DocumentVersionEntity entity = new DocumentVersionEntity();
        entity.setId(UUID.randomUUID());
        entity.setDocumentId(documentId);
        entity.setVersionNumber(number);
        entity.setContentHash(hash);
        entity.setSizeBytes(137L);
        entity.setMimeType("application/pdf");
        entity.setStorageKey(companyId() + "/ab/" + hash);
        entity.setMetadataJson("{}");
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static String hash(int seed) {
        StringBuilder sb = new StringBuilder(64);
        for (int i = 0; i < 64; i++) {
            sb.append(Integer.toHexString((seed + i) % 16));
        }
        return sb.toString();
    }
}
