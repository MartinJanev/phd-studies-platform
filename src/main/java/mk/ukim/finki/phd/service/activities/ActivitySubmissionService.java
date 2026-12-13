package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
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

    // ---- A42.2e: the organiser's intake (diagram A.1) ---------------------------

    /** The event's submissions past DRAFT, in agenda order, with their documents. */
    Intake intake(Long eventId, ActorRole role, String actorUser);

    /** Diagram A.1 „проблем?“: back to the student, with the reason they will read. */
    void returnToStudent(Long submissionId, String reason, ActorRole role, String actorUser);

    /** Accepted; a conference submission joins the end of the agenda (Art. 42(4)). */
    void accept(Long submissionId, ActorRole role, String actorUser);

    /** Swap with the neighbour above ({@code up}) or below on the agenda. */
    void moveOnAgenda(Long submissionId, boolean up, ActorRole role, String actorUser);

    record Intake(ActivityEvent event, List<Row> rows) {}

    record Row(ActivitySubmission submission, List<ActivitySubmissionDocument> documents, List<String> nextStatuses) {}
}
