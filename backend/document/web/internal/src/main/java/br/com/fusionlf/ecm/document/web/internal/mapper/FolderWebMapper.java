package br.com.fusionlf.ecm.document.web.internal.mapper;

import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderFilter;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import br.com.fusionlf.ecm.document.web.internal.dto.DocumentSummaryDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderFilterDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.dto.FolderTreeNodeDTO;

import java.util.List;

public final class FolderWebMapper {

    private FolderWebMapper() {
    }

    public static FolderWebMapper of() {
        return new FolderWebMapper();
    }

    public FolderFilter toFilter(FolderFilterDTO dto) {
        FolderFilter filter = new FolderFilter();
        if (dto != null) {
            filter.setQ(dto.getName());
        }
        return filter;
    }

    public FolderResponseDTO toResponseDTO(Folder domain) {
        if (domain == null) {
            return null;
        }
        FolderResponseDTO dto = new FolderResponseDTO();
        dto.setId(domain.getId());
        dto.setParentId(domain.getParentId());
        dto.setCode(domain.getCode() == null ? null : domain.getCode().name());
        dto.setName(domain.getName());
        dto.setPath(domain.getPath());
        dto.setDepth(domain.getDepth());
        dto.setCreatedBy(domain.getCreatedBy());
        dto.setCreatedAt(domain.getCreatedAt());
        dto.setUpdatedAt(domain.getUpdatedAt());
        dto.setEffectivePermission(domain.getEffectivePermission());
        return dto;
    }

    public FolderTreeNodeDTO toTreeNodeDTO(FolderTreeNode node) {
        if (node == null) {
            return null;
        }
        FolderTreeNodeDTO dto = new FolderTreeNodeDTO();
        dto.setId(node.getId());
        dto.setParentId(node.getParentId());
        dto.setName(node.getName());
        dto.setDepth(node.getDepth());
        dto.setEffectivePermission(node.getEffectivePermission());
        if (node.getChildren() != null) {
            List<FolderTreeNodeDTO> children = node.getChildren().stream()
                    .map(this::toTreeNodeDTO)
                    .toList();
            dto.setChildren(children);
        }
        return dto;
    }

    public DocumentSummaryDTO toSummaryDTO(Document domain) {
        if (domain == null) {
            return null;
        }
        DocumentSummaryDTO dto = new DocumentSummaryDTO();
        dto.setId(domain.getId());
        dto.setTitle(domain.getTitle());
        dto.setStatus(domain.getStatus() == null ? null : domain.getStatus().name());
        dto.setCurrentVersionId(domain.getCurrentVersionId());
        dto.setEffectivePermission(domain.getEffectivePermission());
        return dto;
    }
}
