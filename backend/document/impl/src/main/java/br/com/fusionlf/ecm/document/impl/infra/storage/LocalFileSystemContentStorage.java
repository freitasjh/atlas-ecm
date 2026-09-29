package br.com.fusionlf.ecm.document.impl.infra.storage;

import br.com.fusionlf.ecm.document.api.exception.StorageInconsistentException;
import br.com.fusionlf.ecm.document.api.port.ContentStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Component
public class LocalFileSystemContentStorage implements ContentStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileSystemContentStorage.class);

    private final Path basePath;

    @Autowired
    public LocalFileSystemContentStorage(
            @Value("${atlas.storage.local-path:${java.io.tmpdir}/atlas-storage}") String baseDir) {
        this.basePath = Paths.get(baseDir);
    }

    LocalFileSystemContentStorage(Path basePath) {
        this.basePath = basePath;
    }

    @Override
    public StoredContent store(InputStream content, UUID companyId, String filename, String mimeType) {
        try {
            Files.createDirectories(basePath);
            Path tmp = Files.createTempFile(basePath, "upload-", ".tmp");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long size;

            try (DigestInputStream digestIn = new DigestInputStream(content, digest);
                 OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.WRITE)) {
                size = digestIn.transferTo(out);
            }

            String hash = HexFormat.of().formatHex(digest.digest());
            String prefix = hash.substring(0, 2);

            Path dir = basePath.resolve(companyId.toString()).resolve(prefix);
            Files.createDirectories(dir);
            Path target = dir.resolve(hash);

            if (!Files.exists(target)) {
                Files.move(tmp, target);
            } else {
                Files.deleteIfExists(tmp);
            }

            String storageKey = companyId + "/" + prefix + "/" + hash;
            String resolvedMime = mimeType != null && !mimeType.isBlank() ? mimeType : "application/octet-stream";

            return new StoredContent(storageKey, hash, size, resolvedMime);
        } catch (Exception e) {
            log.error("doc_action=STORE_FAIL company={} file={}", companyId, filename, e);
            throw new StorageInconsistentException("STORAGE_INCONSISTENT: cannot store content", e);
        }
    }

    @Override
    public InputStream load(UUID companyId, String storageKey) {
        Path path = resolve(companyId, storageKey);
        if (!Files.isRegularFile(path)) {
            throw new StorageInconsistentException("STORAGE_INCONSISTENT: content missing for key " + storageKey);
        }
        try {
            return Files.newInputStream(path, StandardOpenOption.READ);
        } catch (IOException e) {
            throw new StorageInconsistentException("STORAGE_INCONSISTENT: cannot read content", e);
        }
    }

    @Override
    public boolean exists(UUID companyId, String storageKey) {
        return Files.isRegularFile(resolve(companyId, storageKey));
    }

    @Override
    public void delete(UUID companyId, String storageKey) {
        try {
            Files.deleteIfExists(resolve(companyId, storageKey));
        } catch (IOException e) {
            log.warn("doc_action=DELETE_FILE_FAIL company={} key={}", companyId, storageKey, e);
        }
    }

    Path resolve(UUID companyId, String storageKey) {
        String normalized = storageKey.startsWith(companyId.toString() + "/")
                ? storageKey.substring(companyId.toString().length() + 1)
                : storageKey;
        Path resolved = basePath.resolve(companyId.toString()).resolve(normalized).normalize();
        Path root = basePath.resolve(companyId.toString()).normalize();
        if (!resolved.startsWith(root)) {
            throw new StorageInconsistentException("STORAGE_INCONSISTENT: invalid storage key");
        }
        return resolved;
    }
}
