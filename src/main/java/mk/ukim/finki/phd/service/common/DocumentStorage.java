package mk.ukim.finki.phd.service.common;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

/**
 * Where uploaded document bytes are kept. Only metadata lives in
 * {@code application_document}; this holds the content and returns a reference stored in
 * {@code storage_ref}.
 *
 * <p>DELIBERATELY AN INTERFACE. The demo implementation
 * ({@link mk.ukim.finki.phd.service.common.impl.LocalDiskDocumentStorage}) writes to a local
 * folder, which is fine while files may be lost freely. Moving to something durable —
 * S3, MinIO, a database column — is one new class plus a property, with no change to the
 * services, screens or schema:
 *
 * <pre>
 *   phd.documents.storage=local     # default, the demo
 *   phd.documents.storage=s3        # a future implementation
 * </pre>
 *
 * <p>Known limitation of the local implementation, accepted for the demo: deleting an
 * application cascades its metadata rows away but leaves the stored bytes behind. The
 * service deletes files explicitly where it can; an orphan is harmless here.
 */
public interface DocumentStorage {

    /**
     * Store the bytes and return the reference to keep in {@code storage_ref}. Inside a
     * transaction that rolls back, the bytes are removed again.
     */
    String store(MultipartFile file);

    InputStream read(String storageRef);

    /** Remove the bytes — inside a transaction, only once it commits. */
    void delete(String storageRef);
}
