package mk.ukim.finki.phd.model.exceptions;

import java.util.List;

/**
 * Submission was attempted while mandatory documents are missing (Art. 25).
 *
 * <p>The database enforces this too, and its message names the raw codes. This carries
 * the codes so the web layer can name the documents in the user's own language instead of
 * showing "APPLICATION_FORM, CV".
 */
public class MissingDocumentsException extends RuntimeException {

    private final List<String> missingDocumentTypeCodes;

    public MissingDocumentsException(List<String> missingDocumentTypeCodes) {
        super("mandatory documents missing: " + String.join(", ", missingDocumentTypeCodes));
        this.missingDocumentTypeCodes = List.copyOf(missingDocumentTypeCodes);
    }

    public List<String> getMissingDocumentTypeCodes() {
        return missingDocumentTypeCodes;
    }
}
