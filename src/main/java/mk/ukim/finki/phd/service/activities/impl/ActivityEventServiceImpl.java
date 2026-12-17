package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.ActivityDefinitionRepository;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.repository.activities.ActivityEventDeadlineChangeRepository;
import mk.ukim.finki.phd.repository.activities.ActivityEventStatusChangeRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.InAppNoticeRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.service.activities.ActivityEventService;
import mk.ukim.finki.phd.service.activities.ActivityEventTransitionService;
import mk.ukim.finki.phd.service.activities.ActivityNotifications;
import mk.ukim.finki.phd.service.common.NotificationService;
import mk.ukim.finki.phd.service.common.NotificationService.Recipient;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ActivityEventServiceImpl implements ActivityEventService {

    private final ActivityDefinitionRepository definitions;
    private final ActivityEventRepository events;
    private final ActivityEventStatusChangeRepository history;
    private final ActivityEventDeadlineChangeRepository extensions;
    private final AppUserRepository users;
    private final ActivityEventTransitionService transitions;
    private final ProgrammeAccess programmeAccess;
    private final DoctoralStudentRepository students;
    private final NotificationService notifications;
    private final InAppNoticeRepository notices;

    public ActivityEventServiceImpl(ActivityDefinitionRepository definitions, ActivityEventRepository events,
                                    ActivityEventStatusChangeRepository history,
                                    ActivityEventDeadlineChangeRepository extensions, AppUserRepository users,
                                    ActivityEventTransitionService transitions, ProgrammeAccess programmeAccess,
                                    DoctoralStudentRepository students, NotificationService notifications,
                                    InAppNoticeRepository notices) {
        this.notices = notices;
        this.extensions = extensions;
        this.definitions = definitions;
        this.events = events;
        this.history = history;
        this.users = users;
        this.transitions = transitions;
        this.programmeAccess = programmeAccess;
        this.students = students;
        this.notifications = notifications;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivityDefinition> definitions(ActorRole role, String actorUser) {
        return programmeAccess.scopeOf(role, actorUser).coversAny() ? definitions.findAllOrdered() : List.of();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivityEvent> events(ActorRole role, String actorUser) {
        return programmeAccess.scopeOf(role, actorUser).coversAny() ? events.findAllOrdered() : List.of();
    }

    @Override
    @Transactional(readOnly = true)
    public Detail detail(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = scoped(eventId, role, actorUser);
        List<ActivityEventStatus> next = events.nextStatuses(eventId, role.name()).stream()
                .map(ActivityEventStatus::valueOf).toList();
        // A42.5b: a conference's → HELD and → ARCHIVED wait on its session (V78); the screen says why.
        Map<ActivityEventStatus, String> gates = new EnumMap<>(ActivityEventStatus.class);
        for (ActivityEventStatus to : next) {
            String gate = events.gate(eventId, to.name());
            if (gate != null) gates.put(to, gate);
        }
        // V80: an organiser extends the deadline while the event is open.
        boolean mayExtend = ActivityEventStatus.OPEN.name().equals(event.getStatus()) && events.organises(role.name());
        return new Detail(event, next, history.findByEventIdOrderByChangedAtAscIdAsc(eventId), gates,
                extensions.findByEventIdOrderByChangedAtAscIdAsc(eventId), mayExtend);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppUser> schoolRepresentatives() {
        // The value the database checks too (V59, activity_event_guard_tg).
        return users.findByRoleAndActiveTrueOrderByFullName("DOCTORAL_BOARD");
    }

    @Override
    @Transactional
    public Long create(Long definitionId, String academicYear, ActorRole role, String actorUser) {
        ActivityDefinition definition = definitions.findById(definitionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noDefinition"));
        programmeAccess.scopeOf(role, actorUser).requireAny();
        ActivityEvent event = new ActivityEvent();
        event.setDefinition(definition);
        event.setAcademicYear(academicYear == null ? null : academicYear.strip());
        return events.saveAndFlush(event).getId();
    }

    @Override
    @Transactional
    public void editDraft(Long eventId, String academicYear, ActorRole role, String actorUser) {
        ActivityEvent event = scoped(eventId, role, actorUser);
        if (!ActivityEventStatus.DRAFT.name().equals(event.getStatus())) {
            throw new IllegalStateException("activities.error.notDraft");
        }
        event.setAcademicYear(academicYear == null ? null : academicYear.strip());
        events.saveAndFlush(event);
    }

    @Override
    @Transactional
    public void step(Long eventId, ActivityEventStatus toStatus, StepInput input, ActorRole role, String actorUser) {
        ActivityEvent event = scoped(eventId, role, actorUser);
        if (input.submissionDeadline() != null) event.setSubmissionDeadline(input.submissionDeadline());
        if (input.heldOn() != null) event.setHeldOn(input.heldOn());
        if (StringUtils.hasText(input.venue())) event.setVenue(input.venue().strip());
        if (input.schoolRepresentativeId() != null) {
            event.setSchoolRepresentative(users.findById(input.schoolRepresentativeId())
                    .orElseThrow(() -> new IllegalArgumentException("activities.error.noRepresentative")));
        }
        // The pending edits and the status reach the database as one UPDATE (the funnel sets
        // its actor without flushing), so the guard sees the date it is asked to require.
        transitions.transition(eventId, toStatus, role, actorUser, StringUtils.hasText(input.note()) ? input.note() : null);
        if (toStatus == ActivityEventStatus.OPEN) {
            announce(event);
        }
    }

    @Override
    @Transactional
    public void extendDeadline(Long eventId, Instant newDeadline, String note, ActorRole role, String actorUser) {
        ActivityEvent event = scoped(eventId, role, actorUser);
        // The database checks all of this again (V80, activity_event_deadline_tg); here each gets its own message.
        if (!ActivityEventStatus.OPEN.name().equals(event.getStatus())) {
            throw new IllegalStateException("activities.error.extend.notOpen");
        }
        if (newDeadline == null) {
            throw new IllegalArgumentException("activities.error.extend.noDeadline");
        }
        if (!newDeadline.isAfter(event.getSubmissionDeadline())) {
            throw new IllegalArgumentException("activities.error.extend.notLater");
        }
        if (!newDeadline.isAfter(Instant.now())) {
            throw new IllegalArgumentException("activities.error.extend.past");
        }
        Instant oldDeadline = event.getSubmissionDeadline();
        transitions.extendDeadline(eventId, newDeadline, role, actorUser, StringUtils.hasText(note) ? note.strip() : null);
        announceExtension(event, oldDeadline, newDeadline);
    }

    /**
     * V80: the extension is announced to everyone the opening was announced to — the students who
     * had the obligation then and their mentors, whether they have applied since or not. Read from
     * the opening's notices (one per account told), so it is exactly that audience. In the
     * extension's transaction, so a refused extension tells no one.
     */
    private void announceExtension(ActivityEvent event, Instant oldDeadline, Instant newDeadline) {
        ActivityDefinition d = event.getDefinition();
        List<Recipient> recipients = notices.findRecipientUserIds(ActivityNotifications.EVENT_OPEN,
                ActivityNotifications.EVENT, event.getId()).stream().map(Recipient::user).toList();
        notifications.enqueue(ActivityNotifications.deadlineExtended(event.getId(), d.activityKind(), d.getOrdinal(),
                event.getAcademicYear(),
                LocalDateTime.ofInstant(oldDeadline, ZoneId.systemDefault()),
                LocalDateTime.ofInstant(newDeadline, ZoneId.systemDefault())), recipients);
    }

    /**
     * Diagram A.1: the announcement goes „до сите студенти (и нивните ментори)“, with the deadline.
     * In the step's transaction, so an event that did not open tells no one. A mentor without an
     * account is on /activities/mentors-without-account instead (A42.8f).
     */
    private void announce(ActivityEvent event) {
        ActivityDefinition d = event.getDefinition();
        Set<Recipient> recipients = new LinkedHashSet<>();
        for (DoctoralStudent student : students.findWithOpenObligation(d.getId())) {
            Application application = student.getApplication();
            recipients.add(Recipient.candidate(application.getCandidate().getId()));
            if (application.getProposedMentorId() != null) {
                recipients.add(Recipient.mentor(application.getProposedMentorId()));
            }
        }
        notifications.enqueue(ActivityNotifications.eventOpen(event.getId(), d.activityKind(), d.getOrdinal(),
                event.getAcademicYear(),
                LocalDateTime.ofInstant(event.getSubmissionDeadline(), ZoneId.systemDefault())), recipients);
    }

    /** The event, if this actor organises: a seminar or conference is shared by every programme (V79). */
    private ActivityEvent scoped(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        programmeAccess.scopeOf(role, actorUser).requireAny();
        return event;
    }
}
