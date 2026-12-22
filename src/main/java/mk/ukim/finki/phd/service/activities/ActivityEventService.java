package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivityEventDeadlineChange;
import mk.ukim.finki.phd.model.activities.ActivityEventStatusChange;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The organiser's side of Art. 42 events (A42.1d): create, edit while DRAFT, and step the
 * lifecycle of diagram A.1. Every call names the actor. A seminar or conference is shared by
 * every programme (V79), so a role bound to programmes (V36) organises all of them once it has
 * any programme, and is refused (AccessDeniedException) with none.
 */
public interface ActivityEventService {

    List<ActivityDefinition> definitions(ActorRole role, String actorUser);

    List<ActivityEvent> events(ActorRole role, String actorUser);

    Detail detail(Long eventId, ActorRole role, String actorUser);

    /** Who may be the школа's претставник: the Стручен совет's accounts (open question #12). */
    List<AppUser> schoolRepresentatives();

    Long create(Long definitionId, String academicYear, ActorRole role, String actorUser);

    void editDraft(Long eventId, String academicYear, ActorRole role, String actorUser);

    /** Record what the step needs (null = leave as is) and take it, in one UPDATE. */
    void step(Long eventId, ActivityEventStatus toStatus, StepInput input, ActorRole role, String actorUser);

    /**
     * Extend the submission deadline of an OPEN event (V83): later than the current one and in the
     * future. Everyone the opening was announced to (the students and their mentors) is told the
     * new deadline, whether they have applied since or not. {@code note} is an optional reason, kept with the extension.
     */
    void extendDeadline(Long eventId, Instant newDeadline, String note, ActorRole role, String actorUser);

    /**
     * {@code gates}: for a next status a database gate refuses now (V78's HELD / ARCHIVED gates of a
     * conference), the name of that gate; the screen explains it and offers no step.
     */
    record Detail(ActivityEvent event, List<ActivityEventStatus> nextStatuses, List<ActivityEventStatusChange> history,
                  Map<ActivityEventStatus, String> gates, List<ActivityEventDeadlineChange> extensions,
                  boolean mayExtendDeadline) {
        public Detail(ActivityEvent event, List<ActivityEventStatus> nextStatuses, List<ActivityEventStatusChange> history,
                      Map<ActivityEventStatus, String> gates) {
            this(event, nextStatuses, history, gates, List.of(), false);
        }

        public Detail(ActivityEvent event, List<ActivityEventStatus> nextStatuses, List<ActivityEventStatusChange> history) {
            this(event, nextStatuses, history, Map.of());
        }
    }

    record StepInput(Instant submissionDeadline, Instant heldOn, String venue, Long schoolRepresentativeId, String note) {}
}
