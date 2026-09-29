package br.com.fusionlf.ecm.document.fake;

import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;

import java.util.UUID;

public final class FolderFake {

    private FolderFake() {
    }

    public static UUID companyId() {
        return UUID.fromString("33333333-3333-3333-3333-333333333333");
    }

    public static FolderEntity fakeRootEntity() {
        FolderEntity entity = new FolderEntity();
        UUID id = UUID.randomUUID();
        entity.setId(id);
        entity.setCompanyId(companyId());
        entity.setParentId(null);
        entity.setCode(FolderCode.ROOT);
        entity.setName("Raiz");
        entity.setPath("/" + id + "/");
        entity.setDepth(0);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static FolderEntity fakeEntity(UUID parentId, String path, int depth) {
        FolderEntity entity = new FolderEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(companyId());
        entity.setParentId(parentId);
        entity.setCode(FolderCode.CUSTOM);
        entity.setName("Pasta " + entity.getId().toString().substring(0, 8));
        entity.setPath(path);
        entity.setDepth(depth);
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static FolderEntity fakeChildOf(FolderEntity parent, String name) {
        FolderEntity entity = new FolderEntity();
        entity.setId(UUID.randomUUID());
        entity.setCompanyId(parent.getCompanyId());
        entity.setParentId(parent.getId());
        entity.setCode(FolderCode.CUSTOM);
        entity.setName(name);
        entity.setDepth(parent.getDepth() + 1);
        entity.setPath(parent.getPath() + entity.getId() + "/");
        entity.setCreatedBy(UUID.randomUUID());
        return entity;
    }

    public static Folder fakeDomain(UUID parentId) {
        Folder folder = new Folder();
        folder.setId(UUID.randomUUID());
        folder.setCompanyId(companyId());
        folder.setParentId(parentId);
        folder.setCode(FolderCode.CUSTOM);
        folder.setName("Pasta Teste");
        folder.setDepth(1);
        return folder;
    }
}
