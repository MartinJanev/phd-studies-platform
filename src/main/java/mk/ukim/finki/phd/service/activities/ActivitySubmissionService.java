package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;

/**
 * A doctoral student's Art. 42 submissions and their documents. A CANDIDATE acts on their own
 * submissions only; an organiser (COORDINATOR, SP_COUNCIL) on those of their programmes (V36).
 */
public interface ActivitySubmissionService {

    /** A42.2c: a new version of one of the submission's documents. The student only, while it is theirs to change. */
    void upload(Long submissionId, String documentType, MultipartFile file, ActorRole role, String actorUser);

    /** Every version, newest first within each type. */
    List<ActivitySubmissionDocument> documents(Long submissionId, ActorRole role, String actorUser);

    Download download(Long documentId, ActorRole role, String actorUser);

    record Download(String fileName, String contentType, InputStream content) {}
}
