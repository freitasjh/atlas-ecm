package br.com.fusionlf.ecm.document.api.converter;

import br.com.fusionlf.ecm.document.api.domain.Folder;

public final class FolderConverter {

    private FolderConverter() {
    }

    public static FolderConverter of() {
        return new FolderConverter();
    }

    public Folder copy(Folder source) {
        if (source == null) {
            return null;
        }
        Folder target = new Folder();
        target.setId(source.getId());
        target.setCompanyId(source.getCompanyId());
        target.setParentId(source.getParentId());
        target.setCode(source.getCode());
        target.setName(source.getName());
        target.setPath(source.getPath());
        target.setDepth(source.getDepth());
        target.setCreatedBy(source.getCreatedBy());
        target.setOwnerCompanyUserId(source.getOwnerCompanyUserId());
        target.setCreatedAt(source.getCreatedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        return target;
    }
}
