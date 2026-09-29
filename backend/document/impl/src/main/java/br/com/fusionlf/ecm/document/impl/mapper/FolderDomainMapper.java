package br.com.fusionlf.ecm.document.impl.mapper;

import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;

public final class FolderDomainMapper {

    private FolderDomainMapper() {
    }

    public static FolderDomainMapper of() {
        return new FolderDomainMapper();
    }

    public Folder toDomain(FolderEntity entity) {
        if (entity == null) {
            return null;
        }
        Folder folder = new Folder();
        folder.setId(entity.getId());
        folder.setCompanyId(entity.getCompanyId());
        folder.setParentId(entity.getParentId());
        folder.setCode(entity.getCode());
        folder.setName(entity.getName());
        folder.setPath(entity.getPath());
        folder.setDepth(entity.getDepth());
        folder.setCreatedBy(entity.getCreatedBy());
        folder.setOwnerCompanyUserId(entity.getOwnerCompanyUserId());
        folder.setCreatedAt(entity.getCreatedAt());
        folder.setUpdatedAt(entity.getUpdatedAt());
        return folder;
    }

    public void copyToEntity(Folder domain, FolderEntity entity) {
        entity.setCompanyId(domain.getCompanyId());
        entity.setParentId(domain.getParentId());
        entity.setCode(domain.getCode());
        entity.setName(domain.getName());
        entity.setPath(domain.getPath());
        entity.setDepth(domain.getDepth());
        entity.setCreatedBy(domain.getCreatedBy());
        entity.setOwnerCompanyUserId(domain.getOwnerCompanyUserId());
    }
}
