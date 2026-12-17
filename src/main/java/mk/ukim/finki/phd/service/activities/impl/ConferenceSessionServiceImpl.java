package mk.ukim.finki.phd.service.activities.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.CommissionMember;
import mk.ukim.finki.phd.model.activities.ConferenceOutcome;
import mk.ukim.finki.phd.model.activities.ConferenceOutcomeSignature;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionStatusChangeRepository;
import mk.ukim.finki.phd.repository.activities.ConferenceOutcomeRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.service.activities.ActivityEventService;
import mk.ukim.finki.phd.service.activities.ActivityEventService.StepInput;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ConferenceSessionServiceImpl implements ConferenceSessionService {

    private static final Set<String> SESSION_STATES = Set.of("PUBLISHED", "HELD", "ARCHIVED");
    private static final List<String> OUTCOMES = List.of(ActivitySubmissionStatus.PASSED.name(),
            ActivitySubmissionStatus.NOT_PASSED.name());
    /** V78 conference_outcome_refusal's actions: recording closes at → HELD, signing does not (M3). */
    private static final String RECORD = "RECORD";
    private static final String SIGN = "SIGN";

    private final ActivityEventRepository events;
    private final ActivitySubmissionRepository submissions;
    private final ActivitySubmissionStatusChangeRepository submissionHistory;
    private final ConferenceOutcomeRepository outcomes;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;
    private final ActivityEventService eventService;

    @PersistenceContext
    private EntityManager em;

    public ConferenceSessionServiceImpl(ActivityEventRepository events, ActivitySubmissionRepository submissions,
                                        ActivitySubmissionStatusChangeRepository submissionHistory,
                                        ConferenceOutcomeRepository outcomes, AppUserRepository users,
                                        ProgrammeAccess programmeAccess, ActivityEventService eventService) {
        this.events = events;
        this.submissions = submissions;
        this.submissionHistory = submissionHistory;
        this.outcomes = outcomes;
        this.users = users;
        this.programmeAccess = programmeAccess;
        this.eventService = eventService;
    }

    // ---- reads -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<SessionRow> sessions(ActorRole role, String actorUser) {
        AppUser acting = staff(role, actorUser);
        Set<Long> sitting = Set.copyOf(outcomes.eventsWhereMember(acting.getId()));
        return events.findConferenceSessions().stream()
                .filter(e -> sitting.contains(e.getId()) || organiser(e, role, actorUser))
                .map(e -> new SessionRow(e.getId(), e.getDefinition().getCode(),
                        e.getAcademicYear(), e.getHeldOn(), e.getVenue(), e.getStatus()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Session session(Long eventId, ActorRole role, String actorUser) {
        AppUser acting = staff(role, actorUser);
        ActivityEvent event = sessionEvent(eventId);
        boolean organiser = organiser(event, role, actorUser);
        if (!organiser && !outcomes.eventsWhereMember(acting.getId()).contains(eventId)) {
            throw new AccessDeniedException("neither an organiser of this conference nor on one of its commissions");
        }

        List<AgendaItem> agenda = new ArrayList<>();
        for (ActivitySubmission s : agenda(eventId)) {
            List<CommissionMember> members = outcomes.approvedMembers(s.getId());
            boolean mine = members.stream().anyMatch(m -> m.getUser().getId().equals(acting.getId()));
            Optional<ConferenceOutcome> outcome = outcomes.findBySubmissionId(s.getId());

            if (!organiser && !mine) {
                agenda.add(new AgendaItem(s.getId(), s.getAgendaPosition(), studentName(s), s.getTitle(), s.getStatus(),
                        false, false, List.of(), null, null, null, null, null, null, List.of(), false));
                continue;
            }
            List<Signer> signers = signers(s, members, outcome);
            List<String> recordable = mine ? OUTCOMES.stream()
                    .filter(o -> outcomes.refusal(s.getId(), o, role.name(), actorUser, RECORD) == null).toList() : List.of();
            boolean maySign = mine && outcome.isPresent()
                    && signers.stream().noneMatch(g -> g.userId().equals(acting.getId()) && g.signed())
                    && outcomes.refusal(s.getId(), outcome.get().getOutcome(), role.name(), actorUser, SIGN) == null;
            agenda.add(new AgendaItem(s.getId(), s.getAgendaPosition(), studentName(s), s.getTitle(), s.getStatus(),
                    true, !members.isEmpty(), signers,
                    outcome.map(ConferenceOutcome::getOutcome).orElse(null),
                    outcome.map(ConferenceOutcome::getNote).orElse(null),
                    outcome.map(o -> o.getRecordedBy().getFullName()).orElse(null),
                    outcome.map(ConferenceOutcome::getRecordedRole).orElse(null),
                    outcome.map(ConferenceOutcome::getRecordedAt).orElse(null),
                    outcome.map(ConferenceOutcome::getVersion).orElse(null),
                    recordable, maySign));
        }
        boolean open = Set.of("PUBLISHED", "HELD").contains(event.getStatus())
                && event.getHeldOn() != null && !event.getHeldOn().isAfter(Instant.now());
        boolean mayMarkHeld = organiser && events.nextStatuses(eventId, role.name()).contains(ActivityEventStatus.HELD.name());
        boolean agendaDone = events.gate(eventId, ActivityEventStatus.HELD.name()) == null;
        return new Session(event, open, organiser, agenda, mayMarkHeld, agendaDone);
    }

    @Override
    @Transactional(readOnly = true)
    public Minutes minutes(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = submissions.findForDisplay(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission"));
        if (!"CONFERENCE".equals(s.getEvent().getDefinition().getKind())) {
            throw new IllegalArgumentException("minutes.error.notConference");
        }
        List<CommissionMember> members = outcomes.approvedMembers(submissionId);
        boolean finalised = "PASSED".equals(s.getStatus()) || "NOT_PASSED".equals(s.getStatus());
        boolean student = role == ActorRole.CANDIDATE;
        if (student) {
            Long candidateId = users.findByUsernameIgnoreCase(actorUser).map(AppUser::getCandidate)
                    .map(Candidate::getId).orElse(null);
            if (!Objects.equals(candidateId, s.getStudent().getApplication().getCandidate().getId())) {
                throw new AccessDeniedException("not this student's записник");
            }
            // The student's copy is the signed one: a draft may still change.
            if (!finalised) {
                throw new AccessDeniedException("the записник is the student's once all three have signed");
            }
        } else {
            AppUser acting = staff(role, actorUser);
            boolean mine = members.stream().anyMatch(m -> m.getUser().getId().equals(acting.getId()));
            // The записник is one student's: an organiser reads it for the students of their programmes (V79).
            boolean organiserOfStudent = events.organises(role.name()) && programmeAccess.scopeOf(role, actorUser)
                    .covers(s.getStudent().getApplication().getCallStudyProgram().getStudyProgram().getId());
            if (!mine && !organiserOfStudent) {
                throw new AccessDeniedException("neither an organiser of the student's programme nor on this commission");
            }
        }

        Optional<ConferenceOutcome> outcome = outcomes.findBySubmissionId(submissionId);
        Instant finalisedAt = !finalised ? null : submissionHistory.findBySubmissionIdOrderByChangedAtAscIdAsc(submissionId)
                .stream().filter(h -> s.getStatus().equals(h.getToStatus()))
                .map(h -> h.getChangedAt()).reduce((a, b) -> b).orElse(null);
        ActivityEvent e = s.getEvent();
        return new Minutes(s.getId(), s.getStudent().getApplication().getCallStudyProgram().getStudyProgram().getName(),
                e.getDefinition().getCode(),
                e.getDefinition().getOrdinal(), e.getDefinition().getSemester(), e.getDefinition().getEcts(),
                e.getAcademicYear(), e.getHeldOn(), e.getVenue(), studentName(s),
                s.getStudent().getMatriculationNumber(), s.getTitle(), s.getAgendaPosition(),
                outcome.map(ConferenceOutcome::getOutcome).orElse(null),
                outcome.map(ConferenceOutcome::getNote).orElse(null),
                outcome.map(o -> o.getRecordedBy().getFullName()).orElse(null),
                outcome.map(ConferenceOutcome::getRecordedAt).orElse(null),
                signers(s, members, outcome), finalised, finalisedAt,
                // The history names staff accounts and cleared signatures: the commission's, not the student's.
                !student, student ? List.of() : outcome.map(o -> outcomes.history(o.getId())).orElse(List.of()));
    }

    // ---- writes ------------------------------------------------------------------------

    @Override
    @Transactional
    public void record(Long eventId, Long submissionId, ActivitySubmissionStatus outcome, String note,
                       Integer expectedVersion, ActorRole role, String actorUser) {
        ActivitySubmission s = onAgenda(eventId, submissionId);
        if (outcome == null || !OUTCOMES.contains(outcome.name())) {
            throw new IllegalArgumentException("session.error.outcome");
        }
        requireAllowed(s.getId(), outcome.name(), RECORD, role, actorUser);
        String text = StringUtils.hasText(note) ? note.strip() : null;

        actor(role, actorUser);
        Optional<ConferenceOutcome> current = outcomes.findBySubmissionId(submissionId);
        if (current.isPresent()) {
            // Optimistic: change only the version the member read. Under READ COMMITTED a change
            // committed meanwhile makes the WHERE fail on the new row version, so nothing is
            // overwritten unseen. The guard locks and re-checks the rest (V78).
            if (!Objects.equals(expectedVersion, current.get().getVersion())) {
                throw new IllegalStateException("session.error.stale");
            }
            int changed = em.createNativeQuery("""
                    UPDATE conference_outcome SET outcome = ?1, note = CAST(?2 AS TEXT)
                     WHERE submission_id = ?3 AND version = ?4""")
                    .setParameter(1, outcome.name()).setParameter(2, text).setParameter(3, submissionId)
                    .setParameter(4, expectedVersion)
                    .executeUpdate();
            if (changed == 0) {
                throw new IllegalStateException("session.error.stale");
            }
        } else {
            if (expectedVersion != null) {
                throw new IllegalStateException("session.error.stale");
            }
            // Another member recording first fails on conference_outcome_one_per_submission_uq.
            em.createNativeQuery("INSERT INTO conference_outcome (submission_id, outcome, note) VALUES (?1, ?2, CAST(?3 AS TEXT))")
                    .setParameter(1, submissionId).setParameter(2, outcome.name()).setParameter(3, text)
                    .executeUpdate();
        }
    }

    @Override
    @Transactional
    public void sign(Long eventId, Long submissionId, int expectedVersion, ActorRole role, String actorUser) {
        onAgenda(eventId, submissionId);
        ConferenceOutcome outcome = outcomes.findBySubmissionId(submissionId)
                .orElseThrow(() -> new IllegalStateException("session.error.noOutcome"));
        requireAllowed(submissionId, outcome.getOutcome(), SIGN, role, actorUser);
        if (outcome.getVersion() != expectedVersion) {
            throw new IllegalStateException("session.error.stale");
        }
        AppUser acting = staff(role, actorUser);
        if (outcomes.signatures(outcome.getId()).stream().anyMatch(g -> g.getUser().getId().equals(acting.getId()))) {
            throw new IllegalStateException("session.error.alreadySigned");
        }
        actor(role, actorUser);
        // The guard locks the record and refuses a version changed since this read (V78, H1).
        em.createNativeQuery("""
                INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role)
                VALUES (?1, ?2, ?3, ?4)""")
                .setParameter(1, outcome.getId()).setParameter(2, acting.getId()).setParameter(3, expectedVersion)
                .setParameter(4, role.name())
                .executeUpdate();
    }

    @Override
    @Transactional
    public void markHeld(Long eventId, ActorRole role, String actorUser) {
        staff(role, actorUser);
        ActivityEvent event = sessionEvent(eventId);
        if (!organiser(event, role, actorUser)) {
            throw new AccessDeniedException("only the organiser marks the conference held");
        }
        String gate = events.gate(eventId, ActivityEventStatus.HELD.name());
        if (gate != null) {
            throw new IllegalStateException("constraint." + gate);
        }
        eventService.step(eventId, ActivityEventStatus.HELD, new StepInput(null, null, null, null, null), role, actorUser);
    }

    // ---- access ------------------------------------------------------------------------

    private AppUser staff(ActorRole role, String actorUser) {
        if (role == null || role == ActorRole.CANDIDATE) {
            throw new AccessDeniedException("a student does not take part in the session here");
        }
        return users.findByUsernameIgnoreCase(actorUser).orElseThrow(() -> new AccessDeniedException("no account"));
    }

    /**
     * An organiser: a role with event-lifecycle edges (V59), acting on some programme (V36). The
     * conference is shared by every programme (V79), so any of them will do.
     */
    private boolean organiser(ActivityEvent event, ActorRole role, String actorUser) {
        return events.organises(role.name())
                && programmeAccess.scopeOf(role, actorUser).coversAny();
    }

    private ActivityEvent sessionEvent(Long eventId) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        if (!"CONFERENCE".equals(event.getDefinition().getKind()) || !SESSION_STATES.contains(event.getStatus())) {
            throw new IllegalArgumentException("session.error.noSession");
        }
        return event;
    }

    private ActivitySubmission onAgenda(Long eventId, Long submissionId) {
        ActivitySubmission s = submissions.findForDisplay(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission"));
        if (!s.getEvent().getId().equals(eventId)) {
            throw new IllegalArgumentException("activities.error.noSubmission");
        }
        return s;
    }

    /** V78's own refusal codes; a non-member is refused as unauthorised, the rest name the unmet rule. */
    private void requireAllowed(Long submissionId, String outcome, String action, ActorRole role, String actorUser) {
        staff(role, actorUser);
        String refusal = outcomes.refusal(submissionId, outcome, role.name(), actorUser, action);
        if ("NOT_MEMBER".equals(refusal)) {
            throw new AccessDeniedException("not on this candidate's approved commission");
        }
        if (refusal != null) {
            throw new IllegalStateException("session.refusal." + refusal);
        }
    }

    private void actor(ActorRole role, String actorUser) {
        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", "");
    }

    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }

    // ---- display -----------------------------------------------------------------------

    /**
     * The candidates on the agenda, in order; a withdrawn one has left it. An ACCEPTED candidate
     * the intake gave no position (data written outside it) is listed last rather than left out:
     * V78 still lets the commission evaluate them, and → HELD waits for them.
     */
    private List<ActivitySubmission> agenda(Long eventId) {
        return submissions.findForIntake(eventId).stream()
                .filter(s -> !"WITHDRAWN".equals(s.getStatus())
                        && (s.getAgendaPosition() != null || "ACCEPTED".equals(s.getStatus())))
                .sorted(Comparator.comparing(ActivitySubmission::getAgendaPosition, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(ActivitySubmission::getId))
                .toList();
    }

    /**
     * The members with their signatures. A member who has signed is shown as the signature
     * recorded them — name, acting role and seat when they signed (M2) — so a later change of the
     * mentor, the representative or the account does not rewrite the записник. The others are
     * shown as they are now, with the seat V78 would record (conference_member_seat).
     */
    private List<Signer> signers(ActivitySubmission s, List<CommissionMember> members, Optional<ConferenceOutcome> outcome) {
        Map<Long, ConferenceOutcomeSignature> signed = outcome.map(o -> outcomes.signatures(o.getId()).stream()
                        .collect(Collectors.toMap(g -> g.getUser().getId(), Function.identity())))
                .orElse(Map.of());
        return members.stream().map(m -> {
            AppUser u = m.getUser();
            ConferenceOutcomeSignature g = signed.get(u.getId());
            return g != null
                    ? new Signer(u.getId(), g.getSignedName(), g.getSignedRole(), g.getSignedSeat(), g.getSignedAt())
                    : new Signer(u.getId(), u.getFullName(), u.getRole(), outcomes.seat(s.getId(), u.getId()), null);
        }).toList();
    }

    private static String studentName(ActivitySubmission s) {
        Candidate c = s.getStudent().getApplication().getCandidate();
        return c.getFirstName() + " " + c.getLastName();
    }
}
