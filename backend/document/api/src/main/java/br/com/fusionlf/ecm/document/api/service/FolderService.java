package br.com.fusionlf.ecm.document.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.Document;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderFilter;
import br.com.fusionlf.ecm.document.api.domain.FolderTreeNode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

public interface FolderService {

    Folder ensureRoot() throws BaseException;

    Folder create(String name, UUID parentId) throws BaseException;

    Folder rename(UUID id, String name) throws BaseException;

    Folder findById(UUID id) throws BaseException;

    Page<Folder> filter(FolderFilter filter, Pageable pageable) throws BaseException;

    Page<Folder> children(UUID id, Pageable pageable) throws BaseException;

    List<FolderTreeNode> tree(Integer depth, UUID rootId) throws BaseException;

    List<Folder> breadcrumb(UUID id) throws BaseException;

    Page<Document> documentsInFolder(UUID id, Pageable pageable) throws BaseException;

    Folder move(UUID id, UUID destinationParentId) throws BaseException;

    void delete(UUID id, boolean force) throws BaseException;
}
