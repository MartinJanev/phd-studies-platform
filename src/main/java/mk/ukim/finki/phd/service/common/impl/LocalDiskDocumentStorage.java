package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.service.common.DocumentStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * The demo storage: files in a local folder (default {@code ./uploads}, gitignored).
 *
 * <p>Chosen because losing these files costs nothing while the system is a demonstration.
 * Swap it by adding another {@link DocumentStorage} bean and setting
 * {@code phd.documents.storage} to its name — nothing else changes.
 */
@Service
@ConditionalOnProperty(name = "phd.documents.storage", havingValue = "local", matchIfMissing = true)
public class LocalDiskDocumentStorage implements DocumentStorage {

    private final Path root;

    public LocalDiskDocumentStorage(@Value("${phd.documents.dir:uploads}") String dir) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
    }

    @Override
    public String store(MultipartFile file) {
        try {
            Files.createDirectories(root);
            // Generated name — a client-supplied filename must never become a path.
            String ref = UUID.randomUUID() + extensionOf(file.getOriginalFilename());
            Path target = resolveInsideRoot(ref);
            file.transferTo(target);
            // A rolled-back transaction leaves no row pointing at these bytes.
            afterTransaction(TransactionSynchronization.STATUS_ROLLED_BACK, () -> deleteNow(ref));
            return ref;
        } catch (IOException e) {
            throw new IllegalStateException("could not store the file: " + e.getMessage(), e);
        }
    }

    @Override
    public InputStream read(String storageRef) {
        try {
            return Files.newInputStream(resolveInsideRoot(storageRef));
        } catch (IOException e) {
            throw new IllegalStateException("could not read the file: " + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String storageRef) {
        // Only once the row's deletion commits: a delete the database refuses rolls back, and
        // the row it kept must still have its bytes.
        afterTransaction(TransactionSynchronization.STATUS_COMMITTED, () -> deleteNow(storageRef));
    }

    /** Runs {@code action} when the current transaction ends with {@code status}; now, if there is none. */
    private static void afterTransaction(int status, Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            if (status == TransactionSynchronization.STATUS_COMMITTED) {
                action.run();
            }
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int outcome) {
                if (outcome == status) {
                    action.run();
                }
            }
        });
    }

    private void deleteNow(String storageRef) {
        try {
            Files.deleteIfExists(resolveInsideRoot(storageRef));
        } catch (IOException | IllegalArgumentException e) {
            // The metadata row is the record that matters; a stray file is not worth failing on.
        }
    }

    /** Guards against a reference like "../../etc/passwd" escaping the storage folder. */
    private Path resolveInsideRoot(String ref) {
        Path target = root.resolve(ref).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("refusing to touch a path outside the storage directory");
        }
        return target;
    }

    private static String extensionOf(String originalName) {
        if (originalName == null) {
            return "";
        }
        int dot = originalName.lastIndexOf('.');
        return dot >= 0 ? originalName.substring(dot).toLowerCase() : "";
    }
}
