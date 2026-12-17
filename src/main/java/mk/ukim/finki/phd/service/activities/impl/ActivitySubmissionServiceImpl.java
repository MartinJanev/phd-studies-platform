package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.repository.activities.ActivityDefinitionRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionStatusChangeRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionDocumentRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.MentorRepository;
import mk.ukim.finki.phd.service.activities.ActivityNotifications;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionTransitionService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.service.common.NotificationService;
import mk.ukim.finki.phd.service.common.NotificationService.Recipient;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class ActivitySubmissionServiceImpl implements ActivitySubmissionService {

    private final ActivitySubmissionRepository submissions;
    private final ActivitySubmissionDocumentRepository documents;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;
    private final DocumentStorage storage;
    private final ActivityEventRepository events;
    private final ActivitySubmissionTransitionService transitions;
    private final ActivityDefinitionRepository definitions;
    private final ActivitySubmissionStatusChangeRepository history;
    private final DoctoralStudentRepository students;
    private final NotificationService notifications;
    private final MentorRepository mentors;

    public ActivitySubmissionServiceImpl(ActivitySubmissionRepository submissions,
                                         ActivitySubmissionDocumentRepository documents, AppUserRepository users,
                                         ProgrammeAccess programmeAccess, DocumentStorage storage,
                                         ActivityEventRepository events, ActivitySubmissionTransitionService transitions,
                                         ActivityDefinitionRepository definitions,
                                         ActivitySubmissionStatusChangeRepository history,
                                         DoctoralStudentRepository students, NotificationService notifications,
                                         MentorRepository mentors) {
        this.mentors = mentors;
        this.notifications = notifications;
        this.definitions = definitions;
        this.history = history;
        this.students = students;
        this.events = events;
        this.transitions = transitions;
        this.submissions = submissions;
        this.documents = documents;
        this.users = users;
        this.programmeAccess = programmeAccess;
        this.storage = storage;
    }

    @Override
    @Transactional
    public void upload(Long submissionId, String documentType, MultipartFile file, ActorRole role, String actorUser) {
        ActivitySubmission submission = readable(submissionId, role, actorUser);
        if (role != ActorRole.CANDIDATE) {
            throw new AccessDeniedException("only the student uploads their documents");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("activities.error.noFile");
        }
        ActivitySubmissionDocument doc = new ActivitySubmissionDocument();
        doc.setSubmission(submission);
        doc.setDocumentType(documentType);
        doc.setFileName(file.getOriginalFilename() == null ? "document" : file.getOriginalFilename());
        doc.setContentType(file.getContentType());   // V62: FK to allowed_document_format
        doc.setSizeBytes(file.getSize());
        doc.setUploadedBy(actorUser);
        String ref = storage.store(file);
        doc.setStorageRef(ref);
        try {
            documents.saveAndFlush(doc);
        } catch (RuntimeException e) {
            // As CandidateApplicationServiceImpl: a refused row must not leave its bytes behind.
            storage.delete(ref);
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivitySubmissionDocument> documents(Long submissionId, ActorRole role, String actorUser) {
        readable(submissionId, role, actorUser);
        return documents.findBySubmissionIdOrderByDocumentTypeAscVersionDesc(submissionId);
    }

    @Override
    @Transactional(readOnly = true)
    public Download download(Long documentId, ActorRole role, String actorUser) {
        ActivitySubmissionDocument doc = documents.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noDocument"));
        readable(doc.getSubmission().getId(), role, actorUser);
        return new Download(doc.getFileName(), doc.getContentType(), storage.read(doc.getStorageRef()));
    }

    // ---- A42.2e ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Intake intake(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        // The event is shared (V79); each organiser checks the applications of their own programmes' students.
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        scope.requireAny();
        List<Row> rows = submissions.findForIntake(eventId).stream()
                .filter(s -> scope.covers(programmeOf(s)))
                .map(s -> new Row(s, documents.findBySubmissionIdOrderByDocumentTypeAscVersionDesc(s.getId()),
                        submissions.nextStatuses(s.getId(), role.name())))
                .toList();
        return new Intake(event, rows);
    }

    @Override
    @Transactional
    public void returnToStudent(Long submissionId, String reason, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if (!StringUtils.hasText(reason)) {
            throw new IllegalArgumentException("activities.error.reasonRequired");
        }
        transitions.transition(submissionId, ActivitySubmissionStatus.RETURNED, role, actorUser, reason.strip());
        // Diagram A.1 „проблем?“: the student is told, with the reason, if the return goes through.
        ActivityDefinition d = s.getEvent().getDefinition();
        notifications.enqueue(ActivityNotifications.submissionReturned(submissionId, d.activityKind(), d.getOrdinal(),
                        s.getEvent().getAcademicYear(), reason.strip()),
                List.of(Recipient.candidate(s.getStudent().getApplication().getCandidate().getId())));
    }

    @Override
    @Transactional
    public void accept(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if ("CONFERENCE".equals(s.getEvent().getDefinition().getKind()) && s.getAgendaPosition() == null) {
            Short last = submissions.maxAgendaPosition(s.getEvent().getId());
            s.setAgendaPosition((short) (last == null ? 1 : last + 1));
        }
        transitions.transition(submissionId, ActivitySubmissionStatus.ACCEPTED, role, actorUser, null);
    }

    @Override
    @Transactional
    public void moveOnAgenda(Long submissionId, boolean up, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if (s.getAgendaPosition() == null) {
            throw new IllegalStateException("activities.error.notOnAgenda");
        }
        List<ActivitySubmission> agenda = submissions.findForIntake(s.getEvent().getId()).stream()
                .filter(o -> o.getAgendaPosition() != null)
                .sorted(Comparator.comparing(ActivitySubmission::getAgendaPosition)).toList();
        int i = agenda.indexOf(s);
        int j = up ? i - 1 : i + 1;
        if (j < 0 || j >= agenda.size()) {
            return; // already first or last
        }
        ActivitySubmission other = agenda.get(j);
        Short mine = s.getAgendaPosition();
        s.setAgendaPosition(other.getAgendaPosition());
        other.setAgendaPosition(mine);   // activity_submission_agenda_uq is deferred to commit
        submissions.saveAll(List.of(s, other));
    }

    // ---- A42.2f ------------------------------------------------------------------

    /** Applications are still arriving, so there is no list to send yet. */
    private static final Set<String> BEFORE_O12 = Set.of(ActivityEventStatus.DRAFT.name(), ActivityEventStatus.OPEN.name());

    /** Accepted, or accepted and since presented: a reprint after the conference lists the same students. */
    private static final Set<String> REGISTERED = Set.of(ActivitySubmissionStatus.ACCEPTED.name(),
            ActivitySubmissionStatus.PASSED.name(), ActivitySubmissionStatus.NOT_PASSED.name());

    @Override
    @Transactional(readOnly = true)
    public O12 o12(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        // О12 is the conference's one list to the школа: every registered student, of every programme.
        programmeAccess.scopeOf(role, actorUser).requireAny();
        if (!"CONFERENCE".equals(event.getDefinition().getKind())) {
            throw new IllegalArgumentException("О12 exists for a conference only");
        }
        if (BEFORE_O12.contains(event.getStatus())) {
            throw new IllegalStateException("О12 is made after the deadline, once the event is CLOSED");
        }
        List<ActivitySubmission> received = submissions.findForIntake(eventId);
        List<ActivitySubmission> registered = received.stream().filter(s -> REGISTERED.contains(s.getStatus())).toList();
        Map<Long, String> mentorNames = mentors.findAllById(registered.stream()
                        .map(s -> s.getStudent().getApplication().getProposedMentorId())
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Mentor::getId, Mentor::displayName));
        return new O12(event,
                registered.stream().map(s -> {
                    var application = s.getStudent().getApplication();
                    var candidate = application.getCandidate();
                    Long mentorId = application.getProposedMentorId();
                    return new RegisteredStudent(candidate.getFirstName() + " " + candidate.getLastName(),
                            s.getStudent().getMatriculationNumber(),
                            application.getCallStudyProgram().getStudyProgram().getCode(),
                            mentorId == null ? null : mentorNames.get(mentorId), s.getTitle());
                }).toList(),
                received.stream().filter(s -> ActivitySubmissionStatus.SUBMITTED.name().equals(s.getStatus())).count());
    }

    // ---- A42.2d ------------------------------------------------------------------

    /** A submission no longer in play: a new one for the same obligation may follow. */
    private static final Set<String> GONE = Set.of("WITHDRAWN", "NOT_PASSED");

    @Override
    @Transactional(readOnly = true)
    public Optional<StudentActivities> forStudent(String username) {
        return student(username).map(st -> {
            List<ActivitySubmission> mine = submissions.findForStudent(st.getId());
            List<ActivityEvent> open = events.findOpen().stream()
                    .filter(e -> !firstConferenceTooEarly(st, e.getDefinition()))
                    .filter(e -> e.getSubmissionDeadline() != null && e.getSubmissionDeadline().isAfter(Instant.now()))
                    .toList();
            List<Obligation> obligations = definitions.findAllOrdered().stream()
                    .map(d -> {
                        ActivitySubmission current = current(mine, d);
                        return new Obligation(d, current, open.stream()
                                .filter(e -> e.getDefinition().getId().equals(d.getId())).toList(),
                                earlier(mine, d, current));
                    })
                    .toList();
            BigDecimal earned = obligations.stream().filter(Obligation::passed)
                    .map(o -> o.definition().getEcts()).reduce(BigDecimal.ZERO, BigDecimal::add);
            return new StudentActivities(st, obligations, earned);
        });
    }

    private static boolean firstConferenceTooEarly(DoctoralStudent student, ActivityDefinition definition) {
        return "CONFERENCE".equals(definition.getKind()) && definition.getOrdinal() == 1
                && (student.getCurrentSemester() == null || student.getCurrentSemester() < 2);
    }

    @Override
    @Transactional
    public Long startDraft(Long eventId, String title, String username) {
        DoctoralStudent st = student(username).orElseThrow(() -> new AccessDeniedException("no досие"));
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        if (!StringUtils.hasText(title)) {
            throw new IllegalArgumentException("activities.error.titleRequired");
        }
        if (firstConferenceTooEarly(st, event.getDefinition())) {
            throw new IllegalStateException("constraint.first_conference_semester_tg");
        }
        // One obligation is done once (V66, V78): no new пријава once one is passed, or while one
        // is past DRAFT and still in play. A NOT_PASSED conference or a withdrawn пријава may be
        // followed by a new one (A42.5d); a second DRAFT stays possible, as before (V66 decides at
        // submission). Checked over every attempt, not only the current one.
        List<ActivitySubmission> attempts = submissions.findForStudent(st.getId()).stream()
                .filter(a -> a.getEvent().getDefinition().getId().equals(event.getDefinition().getId())).toList();
        if (attempts.stream().anyMatch(a -> "PASSED".equals(a.getStatus()))) {
            throw new IllegalStateException("activities.my.error.alreadyPassed");
        }
        if (attempts.stream().anyMatch(a -> !GONE.contains(a.getStatus()) && !"DRAFT".equals(a.getStatus()))) {
            throw new IllegalStateException("constraint.activity_submission_one_obligation_uq");
        }
        ActivitySubmission s = new ActivitySubmission();
        s.setStudent(st);
        s.setEvent(event);
        s.setTitle(title.strip());
        // Art. 42(4): КОНФ-2 / КОНФ-3 present the reviewed paper of the seminar before them.
        ActivityDefinition prerequisite = event.getDefinition().getPrerequisite();
        if (prerequisite != null) {
            s.setPrerequisite(reviewedPapers(st.getId(), prerequisite).stream().findFirst().orElse(null));
        }
        return submissions.saveAndFlush(s).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public SubmissionView view(Long submissionId, String username) {
        ActivitySubmission s = readable(submissionId, ActorRole.CANDIDATE, username);
        ActivityDefinition d = s.getEvent().getDefinition();
        List<String> next = submissions.nextStatuses(submissionId, ActorRole.CANDIDATE.name());
        if ("DRAFT".equals(s.getStatus()) && firstConferenceTooEarly(s.getStudent(), d)) {
            next = next.stream().filter(status -> !"SUBMITTED".equals(status)).toList();
        }
        return new SubmissionView(s,
                documents.findBySubmissionIdOrderByDocumentTypeAscVersionDesc(submissionId),
                history.findBySubmissionIdOrderByChangedAtAscIdAsc(submissionId),
                next,
                documents.typesFor(d.getKind()),
                d.getPrerequisite() == null ? List.of() : reviewedPapers(s.getStudent().getId(), d.getPrerequisite()));
    }

    @Override
    @Transactional
    public void saveDraft(Long submissionId, String title, Short pageCount, Long prerequisiteSubmissionId, String username) {
        ActivitySubmission s = readable(submissionId, ActorRole.CANDIDATE, username);
        if (!StringUtils.hasText(title)) {
            throw new IllegalArgumentException("activities.error.titleRequired");
        }
        s.setTitle(title.strip());
        s.setPageCount(pageCount);
        s.setPrerequisite(prerequisiteSubmissionId == null ? null : submissions.findById(prerequisiteSubmissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission")));
        submissions.saveAndFlush(s);
    }

    @Override
    @Transactional
    public void submit(Long submissionId, String username) {
        readable(submissionId, ActorRole.CANDIDATE, username);
        transitions.transition(submissionId, ActivitySubmissionStatus.SUBMITTED, ActorRole.CANDIDATE, username, null);
    }

    @Override
    @Transactional
    public void withdraw(Long submissionId, String username) {
        readable(submissionId, ActorRole.CANDIDATE, username);
        transitions.transition(submissionId, ActivitySubmissionStatus.WITHDRAWN, ActorRole.CANDIDATE, username, null);
    }

    private Optional<DoctoralStudent> student(String username) {
        return users.findByUsernameIgnoreCase(username).map(AppUser::getCandidate)
                .flatMap(c -> students.findForCandidate(c.getId()).stream().findFirst());
    }

    /**
     * The submission that stands for this obligation: the PASSED one if any (so a newer draft
     * never hides a pass, nor its ECTS), else the latest one still in play, else the latest.
     */
    private static ActivitySubmission current(List<ActivitySubmission> mine, ActivityDefinition d) {
        List<ActivitySubmission> forD = mine.stream()
                .filter(s -> s.getEvent().getDefinition().getId().equals(d.getId()))
                .sorted(Comparator.comparing(ActivitySubmission::getId).reversed()).toList();
        return forD.stream().filter(s -> "PASSED".equals(s.getStatus())).findFirst()
                .or(() -> forD.stream().filter(s -> !GONE.contains(s.getStatus())).findFirst())
                .orElse(forD.isEmpty() ? null : forD.get(0));
    }

    /** Every other submission for this obligation, newest first: the earlier attempts (A42.5d). */
    private static List<ActivitySubmission> earlier(List<ActivitySubmission> mine, ActivityDefinition d,
                                                    ActivitySubmission current) {
        return mine.stream()
                .filter(s -> s.getEvent().getDefinition().getId().equals(d.getId()) && s != current)
                .sorted(Comparator.comparing(ActivitySubmission::getId).reversed()).toList();
    }

    /** The student's REVIEWED or PASSED papers for the given seminar, newest first (D6, D11). */
    private List<ActivitySubmission> reviewedPapers(Long studentId, ActivityDefinition seminar) {
        return submissions.findForStudent(studentId).stream()
                .filter(p -> p.getEvent().getDefinition().getId().equals(seminar.getId()))
                .filter(p -> "REVIEWED".equals(p.getStatus()) || "PASSED".equals(p.getStatus()))
                .sorted(Comparator.comparing(ActivitySubmission::getId).reversed()).toList();
    }

    /** The programme the submission's student studies on: the one its organiser acts for (V79). */
    private static Long programmeOf(ActivitySubmission s) {
        return s.getStudent().getApplication().getCallStudyProgram().getStudyProgram().getId();
    }

    /** The submission, if this actor may see it: its student, or an organiser of the student's programme. */
    ActivitySubmission readable(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = submissions.findForDisplay(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission"));
        if (role == ActorRole.CANDIDATE) {
            Long candidateId = users.findByUsernameIgnoreCase(actorUser)
                    .map(AppUser::getCandidate).map(c -> c.getId()).orElse(null);
            if (!Objects.equals(candidateId, s.getStudent().getApplication().getCandidate().getId())) {
                throw new AccessDeniedException("not this student's submission");
            }
        } else {
            programmeAccess.scopeOf(role, actorUser).require(programmeOf(s));
        }
        return s;
    }
}
