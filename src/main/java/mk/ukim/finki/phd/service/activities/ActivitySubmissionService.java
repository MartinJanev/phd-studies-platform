package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.activities.ActivitySubmissionStatusChange;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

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

    // ---- A42.2f: О12, for the школа за докторски студии (diagram A.1) --------------

    /**
     * „Список на студенти пријавени за годишна конференција“, once the event is past its
     * deadline (CLOSED or later). Conferences only: diagram A.1 has no such form for a seminar.
     */
    O12 o12(Long eventId, ActorRole role, String actorUser);

    /**
     * @param students  the accepted applications, in agenda order
     * @param unchecked applications still waiting for the organiser, and so not on the list
     */
    record O12(ActivityEvent event, List<RegisteredStudent> students, long unchecked) {}

    /** @param mentor null when the досие names none */
    record RegisteredStudent(String name, String matriculationNumber, String programme, String mentor, String title) {}

    // ---- A42.2d: the student's own screen ------------------------------------------
    // The student acts as CANDIDATE on their own submissions, which is the one role this
    // service names itself (the exception the project rules allow).

    /** The five obligations of the student's programme, or empty when this account has no досие. */
    java.util.Optional<StudentActivities> forStudent(String username);

    /** A new draft for an open event. For КОНФ-2/3 the student's reviewed seminar paper is preselected. */
    Long startDraft(Long eventId, String title, String username);

    SubmissionView view(Long submissionId, String username);

    /** Title, pages and the presented paper, while the submission is a draft or returned. */
    void saveDraft(Long submissionId, String title, Short pageCount, Long prerequisiteSubmissionId, String username);

    void submit(Long submissionId, String username);

    void withdraw(Long submissionId, String username);

    record StudentActivities(DoctoralStudent student, List<Obligation> obligations, BigDecimal ectsEarned) {}

    /**
     * One obligation: its current submission, the events open for it now, and the earlier
     * attempts (A42.5d: a NOT_PASSED or WITHDRAWN one stays, with its history, when the student
     * applies again). {@code current} is the PASSED submission if there is one — completion and
     * ECTS never depend on a newer draft — else the latest one still in play, else the latest.
     */
    record Obligation(ActivityDefinition definition, ActivitySubmission current, List<ActivityEvent> openEvents,
                      List<ActivitySubmission> earlier) {
        public boolean passed() {
            return current != null && "PASSED".equals(current.getStatus());
        }

        /** A new пријава is possible: none yet, or the current one is no longer in play. */
        public boolean mayApply() {
            return current == null || "WITHDRAWN".equals(current.getStatus()) || "NOT_PASSED".equals(current.getStatus());
        }

        /**
         * A42.5d: the next пријава is a retake — a new one is possible and some attempt in the
         * whole history was not passed (a withdrawn retake is still a retake).
         */
        public boolean retake() {
            return mayApply() && !passed()
                    && Stream.concat(Stream.ofNullable(current), earlier.stream())
                            .anyMatch(s -> "NOT_PASSED".equals(s.getStatus()));
        }
    }

    record SubmissionView(ActivitySubmission submission, List<ActivitySubmissionDocument> documents,
                          List<ActivitySubmissionStatusChange> history, List<String> nextStatuses,
                          List<String> documentTypes, List<ActivitySubmission> prerequisiteOptions) {
        public boolean editable() {
            return "DRAFT".equals(submission.getStatus()) || "RETURNED".equals(submission.getStatus());
        }

        /** The reason of the latest return, which is what the student has to correct. */
        public String returnReason() {
            for (int i = history.size() - 1; i >= 0; i--) {
                if ("RETURNED".equals(history.get(i).getToStatus())) return history.get(i).getNote();
            }
            return null;
        }
    }
}
