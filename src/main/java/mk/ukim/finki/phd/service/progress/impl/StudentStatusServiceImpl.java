package mk.ukim.finki.phd.service.progress.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudentDeadlineExtension;
import mk.ukim.finki.phd.model.enrollment.StudentHold;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.HoldGround;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;
import mk.ukim.finki.phd.model.enumerations.StudentStatus;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentDeadlineExtensionRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentHoldRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentStatusChangeRepository;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
import org.springframework.security.access.AccessDeniedException;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Implements the app-side of V35; PostgreSQL remains the authority for its invariants. */
@Service
public class StudentStatusServiceImpl implements StudentStatusService {

    /** Art. 76(1). */
    private static final int YEARS_TO_COMPLETE = 6;
    /** Art. 76(3). */
    private static final int MAX_EXTENSION_MONTHS = 24;

    private final DoctoralStudentRepository students;
    private final StudentHoldRepository holds;
    private final StudentDeadlineExtensionRepository extensions;
    private final StudentStatusChangeRepository history;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;

    /** Same connection as the UPDATE, or the guard sees no actor — see ApplicationTransitionServiceImpl. */
    @PersistenceContext
    private EntityManager em;

    public StudentStatusServiceImpl(DoctoralStudentRepository students, StudentHoldRepository holds,
                                    StudentDeadlineExtensionRepository extensions,
                                    StudentStatusChangeRepository history, AppUserRepository users,
                                    ProgrammeAccess programmeAccess) {
        this.programmeAccess = programmeAccess;
        this.students = students;
        this.holds = holds;
        this.extensions = extensions;
        this.history = history;
        this.users = users;
    }

    // ---- reading ----------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<Overview> students(ActorRole role, String actorUser) {
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        return overviews(students.findAllForDisplay().stream()
                .filter(s -> scope.covers(s.getApplication().getCallStudyProgram().getStudyProgram().getId()))
                .toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Overview> forCandidate(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getCandidate() == null) {
            return List.of();
        }
        return overviews(students.findForCandidate(user.getCandidate().getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public Detail detail(Long studentId, ActorRole role, String actorUser) {
        DoctoralStudent student = students.findByIdForDisplay(studentId)
                .orElseThrow(() -> new IllegalArgumentException("no student " + studentId));
        programmeAccess.require(role, actorUser, student.getApplication());
        List<StudentHold> studentHolds = holds.findByStudentIdOrderByStartedOnAscIdAsc(studentId);
        List<StudentDeadlineExtension> studentExtensions =
                extensions.findByStudentIdOrderByGrantedAtAscIdAsc(studentId);
        return new Detail(overview(student, studentHolds, studentExtensions), studentHolds, studentExtensions,
                history.findByStudentIdOrderByChangedAtAscIdAsc(studentId));
    }

    private List<Overview> overviews(List<DoctoralStudent> list) {
        List<Long> ids = list.stream().map(DoctoralStudent::getId).toList();
        Map<Long, List<StudentHold>> holdsByStudent = holds.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(h -> h.getStudent().getId()));
        Map<Long, List<StudentDeadlineExtension>> extensionsByStudent = extensions.findByStudentIdIn(ids).stream()
                .collect(Collectors.groupingBy(e -> e.getStudent().getId()));
        return list.stream()
                .map(s -> overview(s, holdsByStudent.getOrDefault(s.getId(), List.of()),
                        extensionsByStudent.getOrDefault(s.getId(), List.of())))
                .toList();
    }

    /**
     * Art. 76(1) counts „од денот на почетокот на семестарот во кој се запишал“. The semester start
     * is not recorded; the конкурс's start of teaching is the closest recorded date, and is
     * what is used. Assumption — open-regulatory-questions.md #15.
     */
    private Overview overview(DoctoralStudent student, List<StudentHold> studentHolds,
                              List<StudentDeadlineExtension> studentExtensions) {
        LocalDate today = today();
        LocalDate start = student.getApplication().getCallStudyProgram().getCall().getTeachingStartsOn();
        if (start == null) {
            start = student.getEnrolledAt().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        int extensionMonths = studentExtensions.stream().mapToInt(StudentDeadlineExtension::getMonths).sum();
        boolean clockStopped = false;
        long daysOnHold = 0;
        for (StudentHold hold : studentHolds) {
            LocalDate end = hold.getEndedOn();
            if (end == null) {
                clockStopped = true;
                end = today;
            }
            daysOnHold += Math.max(0, ChronoUnit.DAYS.between(hold.getStartedOn(), end));
        }
        LocalDate deadline = start.plusYears(YEARS_TO_COMPLETE).plusMonths(extensionMonths).plusDays(daysOnHold);
        return new Overview(student, deadline, clockStopped, !clockStopped && today.isAfter(deadline),
                extensionMonths);
    }

    // ---- changing ---------------------------------------------------------------

    @Override
    @Transactional
    public void putOnHold(Long studentId, HoldGround ground, String decisionRef, LocalDate startedOn,
                          ActorRole role, String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        requireStatus(student, StudentStatus.ENROLLED_DOCTORAL);
        if (ground == null || startedOn == null) {
            throw new IllegalArgumentException("students.error.holdIncomplete");
        }
        if (!StringUtils.hasText(decisionRef)) {
            throw new IllegalArgumentException("students.error.decisionRequired");
        }
        if (startedOn.isAfter(today())) {
            throw new IllegalArgumentException("students.error.futureDate");
        }
        StudentHold hold = new StudentHold();
        hold.setStudent(student);
        hold.setGround(ground.name());
        hold.setDecisionRef(decisionRef.strip());
        hold.setStartedOn(startedOn);
        // The period first, the status after: V35 opens a hold only for a student who is
        // studying, and lets the status reach ON_HOLD only once an open hold exists.
        holds.saveAndFlush(hold);
        change(student, StudentStatus.ON_HOLD, null, decisionRef.strip(), role, actorUser);
    }

    @Override
    @Transactional
    public void resume(Long studentId, LocalDate on, String note, ActorRole role, String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        if (StudentStatus.ON_HOLD.name().equals(student.getAcademicStatus())) {
            if (on == null) {
                throw new IllegalArgumentException("students.error.resumeDate");
            }
            closeHold(studentId, on);
        } else {
            requireStatus(student, StudentStatus.INTERRUPTED);
        }
        change(student, StudentStatus.ENROLLED_DOCTORAL, null, note, role, actorUser);
    }

    @Override
    @Transactional
    public void interrupt(Long studentId, String note, ActorRole role, String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        requireStatus(student, StudentStatus.ENROLLED_DOCTORAL);
        change(student, StudentStatus.INTERRUPTED, null, note, role, actorUser);
    }

    @Override
    @Transactional
    public void end(Long studentId, StudentEndReason reason, String note, ActorRole role, String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        if (reason == null) {
            throw new IllegalArgumentException("students.error.reasonRequired");
        }
        if (StudentStatus.ENDED.name().equals(student.getAcademicStatus())) {
            throw new IllegalStateException("students.error.ended");
        }
        boolean onHold = StudentStatus.ON_HOLD.name().equals(student.getAcademicStatus());
        switch (reason) {
            case DEADLINE_EXPIRED -> {
                // Art. 76(2). On hold the clock is stopped (77(4)), so it cannot have run out.
                Overview now = overview(student, holds.findByStudentIdOrderByStartedOnAscIdAsc(studentId),
                        extensions.findByStudentIdOrderByGrantedAtAscIdAsc(studentId));
                if (!now.deadlinePassed()) {
                    throw new IllegalStateException("students.error.deadlineNotPassed");
                }
            }
            case NOT_REACTIVATED -> {
                // Art. 78(4) is about a мирување that was not reactivated.
                if (!onHold) {
                    throw new IllegalStateException("students.error.notOnHold");
                }
            }
            case BY_LAW -> {
                // Art. 86(1) points outside the Правилник, so the record has to say what happened.
                if (!StringUtils.hasText(note)) {
                    throw new IllegalArgumentException("students.error.noteRequired");
                }
            }
        }
        if (onHold) {
            closeHold(studentId, today());
        }
        change(student, StudentStatus.ENDED, reason, note, role, actorUser);
    }

    @Override
    @Transactional
    public void extendDeadline(Long studentId, int months, String decisionRef, ActorRole role,
                               String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        if (StudentStatus.ENDED.name().equals(student.getAcademicStatus())) {
            throw new IllegalStateException("students.error.ended");
        }
        if (!StringUtils.hasText(decisionRef)) {
            throw new IllegalArgumentException("students.error.decisionRequired");
        }
        Overview now = overview(student, holds.findByStudentIdOrderByStartedOnAscIdAsc(studentId),
                extensions.findByStudentIdOrderByGrantedAtAscIdAsc(studentId));
        // Art. 76(3): „пред истекот на рокот за студирање“.
        if (now.deadlinePassed()) {
            throw new IllegalStateException("students.error.deadlinePassed");
        }
        // V35's doctoral_student_extension_total_tg is the authority; this gives the message.
        if (months < 1 || now.extensionMonths() + months > MAX_EXTENSION_MONTHS) {
            throw new IllegalArgumentException("students.error.extensionLimit");
        }
        extensions.saveAndFlush(new StudentDeadlineExtension(student, months, decisionRef.strip(), actorUser));
    }

    @Override
    @Transactional
    public void recordSemester(Long studentId, short semester, String note, ActorRole role, String actorUser) {
        DoctoralStudent student = require(studentId, role, actorUser);
        requireStatus(student, StudentStatus.ENROLLED_DOCTORAL);
        if (!StringUtils.hasText(note)) {
            throw new IllegalArgumentException("students.error.noteRequired");
        }
        if (semester < 1 || semester > 6 || Short.valueOf(semester).equals(student.getCurrentSemester())) {
            throw new IllegalArgumentException("students.semester.invalid");
        }
        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", note.strip());
        student.setCurrentSemester(semester);
        students.saveAndFlush(student);
    }

    // ---- helpers ----------------------------------------------------------------

    /**
     * The student, if this actor may act on their programme (V36). V37's trigger refuses a
     * status change again; granting an extension and opening a hold carry no role in the
     * database, so for those this is the only check.
     */
    private DoctoralStudent require(Long studentId, ActorRole role, String actorUser) {
        DoctoralStudent student = students.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("no student " + studentId));
        programmeAccess.require(role, actorUser, student.getApplication());
        return student;
    }

    private static void requireStatus(DoctoralStudent student, StudentStatus expected) {
        if (!expected.name().equals(student.getAcademicStatus())) {
            throw new IllegalStateException("students.error.wrongStatus");
        }
    }

    private void closeHold(Long studentId, LocalDate on) {
        StudentHold hold = holds.findByStudentIdAndEndedOnIsNull(studentId)
                .orElseThrow(() -> new IllegalStateException("students.error.wrongStatus"));
        if (on.isBefore(hold.getStartedOn()) || on.isAfter(today())) {
            throw new IllegalArgumentException("students.error.resumeDate");
        }
        hold.setEndedOn(on);
        holds.saveAndFlush(hold);
    }

    private void change(DoctoralStudent student, StudentStatus to, StudentEndReason reason, String note,
                        ActorRole role, String actorUser) {
        if (role == null || !StringUtils.hasText(actorUser)) {
            throw new IllegalArgumentException("role and actorUser are required — every status change records an actor");
        }
        // Transaction-scoped, so they cannot leak to the next user of this pooled connection.
        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", StringUtils.hasText(note) ? note.strip() : "");
        student.setAcademicStatus(to.name());
        student.setEndedReason(reason == null ? null : reason.name());
        students.saveAndFlush(student);
    }

    /** {@code set_config(key, value, true)} — the parameterisable form of SET LOCAL. */
    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }

    private static LocalDate today() {
        return LocalDate.now(Clock.systemDefaultZone());
    }
}
