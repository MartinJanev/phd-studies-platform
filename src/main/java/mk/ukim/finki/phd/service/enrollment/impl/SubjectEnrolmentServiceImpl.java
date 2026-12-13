package mk.ukim.finki.phd.service.enrollment.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.CourseTeacher;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import mk.ukim.finki.phd.model.enrollment.SubjectChangeRequest;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseTeacherRepository;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentCourseEnrolmentRepository;
import mk.ukim.finki.phd.repository.enrollment.SubjectChangeRequestRepository;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
import mk.ukim.finki.phd.subjects.SelectionRules;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SubjectEnrolmentServiceImpl implements SubjectEnrolmentService {

    /**
     * The statuses from which a mentor may act. FINAL_ACCEPTED is the gate
     * (decided 2026-09-23); ENROLLED follows it, and a candidate who has enrolled
     * must not lose access to a selection made just before.
     *
     * <p>Mirrored by the V24 trigger — change both together.
     */
    private static final Set<String> ACTS_FROM = Set.of("FINAL_ACCEPTED", "ENROLLED");

    private static final List<Short> SEMESTERS_WITH_COURSES = List.of((short) 1, (short) 2);

    private final ApplicationRepository applications;
    private final CourseRepository courses;
    private final CourseTeacherRepository courseTeachers;
    private final StudentCourseEnrolmentRepository enrolments;
    private final AppUserRepository users;
    private final SubjectChangeRequestRepository changeRequests;
    private final CrossProgrammeReviewRepository reviews;

    @PersistenceContext
    private EntityManager em;

    public SubjectEnrolmentServiceImpl(ApplicationRepository applications, CourseRepository courses,
                                       CourseTeacherRepository courseTeachers,
                                       StudentCourseEnrolmentRepository enrolments,
                                       AppUserRepository users,
                                       SubjectChangeRequestRepository changeRequests,
                                       CrossProgrammeReviewRepository reviews) {
        this.reviews = reviews;
        this.changeRequests = changeRequests;
        this.applications = applications;
        this.courses = courses;
        this.courseTeachers = courseTeachers;
        this.enrolments = enrolments;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public SubjectSelection selectionFor(Long applicationId, String mentorUsername) {
        Application application = requireOwnCandidate(applicationId, mentorUsername);

        List<StudentCourseEnrolment> chosen = enrolments.findForApplication(applicationId);
        Map<Long, List<String>> teacherNames = teacherNamesByCourse();
        Map<Long, Set<Long>> teacherIds = teacherIdsByCourse();
        SelectionRules.Structure structure = structureFor(application);

        SelectionRules.Evaluation evaluation = SelectionRules.evaluate(
                chosen.stream()
                        .map(e -> toRuleView(e.getCourse(), teacherIds))
                        .toList(),
                structure);

        BigDecimal semesterCap = studyProgram(application).getSemesterEctsMax();
        List<Semester> semesters = SEMESTERS_WITH_COURSES.stream()
                .map(n -> buildSemester(n, chosen, teacherNames, semesterCap))
                .toList();

        Set<Long> alreadyChosen = chosen.stream().map(e -> e.getCourse().getId()).collect(Collectors.toSet());
        List<CourseGroup> available = buildPickers(alreadyChosen, chosen, teacherNames, teacherIds, structure);

        return new SubjectSelection(
                applicationId,
                application.getCandidate().getFirstName() + " " + application.getCandidate().getLastName(),
                application.getApplicationCode(),
                application.getCallStudyProgram().getCall().getAcademicYear(),
                application.getStatus(),
                semesters,
                available,
                evaluation,
                changeRequests.selectionFrozen(applicationId),
                reviews.findCovering(applicationId).orElse(null));
    }

    @Override
    @Transactional
    public void addCourse(Long applicationId, Long courseId, short semester, String mentorUsername) {
        Application application = lockOwnCandidate(applicationId, mentorUsername);
        requireEditableSelection(applicationId);
        Course course = courses.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("no course " + courseId));
        addCourse(application, course, semester, mentorUsername);
    }

    private StudentCourseEnrolment addCourse(Application application, Course course, short semester, String mentorUsername) {
        Long applicationId = application.getId();
        if (enrolments.findByApplicationIdAndCourseId(applicationId, course.getId()).isPresent()) {
            throw new IllegalStateException("subject.error.already-chosen");
        }
        if (!course.availableInSemester(semester)) {
            throw new IllegalStateException("subject.error.wrong-semester");
        }

        // Checked here so the mentor gets a named reason; V25/V41 enforce the same
        // bounds in the database, which is what makes them unbypassable.
        List<StudentCourseEnrolment> chosen = enrolments.findForApplication(applicationId);

        // Art. 74(1): „во еден семестар запишуваат до 30 ЕКТС-кредити“ (RC.5).
        BigDecimal semesterEcts = chosen.stream()
                .filter(e -> e.getSemester() == semester)
                .map(e -> e.getCourse().getEcts())
                .reduce(course.getEcts(), BigDecimal::add);
        if (semesterEcts.compareTo(studyProgram(application).getSemesterEctsMax()) > 0) {
            throw new IllegalStateException("subject.error.semester-cap");
        }

        Map<Long, Set<Long>> teacherIds = teacherIdsByCourse();
        List<SelectionRules.ChosenCourse> current = chosen.stream()
                .map(e -> toRuleView(e.getCourse(), teacherIds))
                .toList();
        String broken = SelectionRules.brokenUpperBound(current, toRuleView(course, teacherIds),
                structureFor(application));
        if (broken != null) {
            throw new IllegalStateException(broken);
        }

        StudentCourseEnrolment enrolment = new StudentCourseEnrolment();
        enrolment.setApplication(application);
        enrolment.setCourse(course);
        enrolment.setSemester(semester);
        enrolment.setAcademicYear(application.getCallStudyProgram().getCall().getAcademicYear());
        enrolment.setSelectedBy(mentorUsername);
        enrolment.setSelectedAt(Instant.now());
        return enrolments.save(enrolment);
    }

    @Override
    @Transactional
    public void removeCourse(Long applicationId, Long courseId, String mentorUsername) {
        lockOwnCandidate(applicationId, mentorUsername);
        requireEditableSelection(applicationId);

        StudentCourseEnrolment enrolment = enrolments
                .findByApplicationIdAndCourseId(applicationId, courseId)
                .orElseThrow(() -> new IllegalArgumentException("subject.error.not-chosen"));

        if (enrolment.isSigned()) {
            throw new IllegalStateException("subject.error.signed-frozen");
        }
        enrolments.delete(enrolment);
    }

    @Override
    @Transactional
    public void applyApprovedChange(Long applicationId, Long requestId, List<Short> semesters, String mentorUsername) {
        Application application = lockOwnCandidate(applicationId, mentorUsername);
        SubjectChangeRequest request = changeRequests.findForDisplay(requestId)
                .filter(r -> r.getApplication().getId().equals(applicationId))
                .orElseThrow(() -> new IllegalArgumentException("subjectChange.error.noRequest"));
        if (!"ENROLLED".equals(application.getStatus()) || !request.canApply()) {
            throw new IllegalStateException("subjectChange.error.notApplicable");
        }

        var adds = request.getItems().stream().filter(i -> "ADD".equals(i.getAction())).toList();
        List<Short> requestedSemesters = semesters == null ? List.of() : semesters;
        if (requestedSemesters.size() != adds.size() || requestedSemesters.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("subject.error.wrong-semester");
        }
        Map<Long, StudentCourseEnrolment> current = enrolments.findForApplication(applicationId).stream()
                .collect(Collectors.toMap(e -> e.getCourse().getId(), Function.identity()));
        var drops = new ArrayList<StudentCourseEnrolment>();
        for (var item : request.getItems()) {
            if (!"DROP".equals(item.getAction())) {
                continue;
            }
            StudentCourseEnrolment chosen = current.get(item.getCourse().getId());
            if (chosen != null) {
                drops.add(chosen);
            } else if (item.getLegacyReleasedAt() == null) {
                throw new IllegalStateException("subject.error.not-chosen");
            }
        }

        // The database permits exactly this request's rows and requires it to finish by commit.
        em.createNativeQuery("SELECT set_config('app.subject_change_request_id', ?1, true)")
                .setParameter(1, requestId.toString()).getSingleResult();
        enrolments.deleteAll(drops);
        enrolments.flush();

        List<StudentCourseEnrolment> added = new ArrayList<>();
        for (int index = 0; index < adds.size(); index++) {
            Course course = adds.get(index).getCourse();
            StudentCourseEnrolment chosen = current.get(course.getId());
            added.add(chosen == null
                    ? addCourse(application, course, requestedSemesters.get(index), mentorUsername)
                    : chosen);
        }
        requireRulesSatisfied(applicationId);

        // Applying the change also signs the added subjects. Unrelated signatures stay as they were.
        Instant now = Instant.now();
        for (StudentCourseEnrolment enrolment : added) {
            if (!enrolment.isSigned()) {
                enrolment.setSignedBy(mentorUsername);
                enrolment.setSignedAt(now);
            }
        }
        enrolments.flush();
        request.setAppliedBy(mentorUsername);
        request.setAppliedAt(now);
        changeRequests.saveAndFlush(request);
    }

    @Override
    @Transactional
    public void sign(Long enrolmentId, String mentorUsername) {
        StudentCourseEnrolment enrolment = enrolments.findById(enrolmentId)
                .orElseThrow(() -> new IllegalArgumentException("no enrolment " + enrolmentId));
        Long applicationId = enrolment.getApplication().getId();
        lockOwnCandidate(applicationId, mentorUsername);
        em.refresh(enrolment);

        if (enrolment.isSigned()) {
            return;
        }
        requireRulesSatisfied(applicationId);

        enrolment.setSignedBy(mentorUsername);
        enrolment.setSignedAt(Instant.now());
        enrolments.save(enrolment);
    }

    @Override
    @Transactional
    public void signAll(Long applicationId, String mentorUsername) {
        lockOwnCandidate(applicationId, mentorUsername);
        requireRulesSatisfied(applicationId);

        Instant now = Instant.now();
        List<StudentCourseEnrolment> unsigned = enrolments.findForApplication(applicationId).stream()
                .filter(e -> !e.isSigned())
                .toList();

        if (unsigned.isEmpty()) {
            throw new IllegalStateException("subject.error.nothing-to-sign");
        }
        for (StudentCourseEnrolment e : unsigned) {
            e.setSignedBy(mentorUsername);
            e.setSignedAt(now);
        }
        enrolments.saveAll(unsigned);
    }

    @Override
    @Transactional
    public void withdrawSignature(Long enrolmentId, String mentorUsername) {
        StudentCourseEnrolment enrolment = enrolments.findById(enrolmentId)
                .orElseThrow(() -> new IllegalArgumentException("no enrolment " + enrolmentId));
        Application application = lockOwnCandidate(enrolment.getApplication().getId(), mentorUsername);
        em.refresh(enrolment);
        if (enrolment.isSigned() && "ENROLLED".equals(application.getStatus())) {
            throw new IllegalStateException("subject.error.enrolled-frozen");
        }

        enrolment.setSignedBy(null);
        enrolment.setSignedAt(null);
        enrolments.save(enrolment);
    }

    // ---------------------------------------------------------------------

    private Application lockOwnCandidate(Long applicationId, String mentorUsername) {
        // Same lock as V41 and V67. Serialize selection edits and signing before reading subject rows.
        em.createNativeQuery("SELECT id FROM application WHERE id = ?1 FOR NO KEY UPDATE")
                .setParameter(1, applicationId).getResultList();
        return requireOwnCandidate(applicationId, mentorUsername);
    }

    private void requireEditableSelection(Long applicationId) {
        if (changeRequests.selectionFrozen(applicationId)) {
            throw new IllegalStateException("subject.error.enrolled-frozen");
        }
    }

    /**
     * Rule 1 is a lower bound, so it can only be applied at the moment the choice
     * is closed — signing. Rules 2 and 3 are re-checked here too, since a
     * selection could in principle have been assembled before they existed.
     */
    private void requireRulesSatisfied(Long applicationId) {
        Map<Long, Set<Long>> teacherIds = teacherIdsByCourse();
        Application application = applications.findById(applicationId).orElseThrow();
        SelectionRules.Evaluation evaluation = SelectionRules.evaluate(
                enrolments.findForApplication(applicationId).stream()
                        .map(e -> toRuleView(e.getCourse(), teacherIds))
                        .toList(),
                structureFor(application));

        if (!evaluation.hasEnoughTeachers()) {
            throw new IllegalStateException("subject.error.too-few-teachers");
        }
        if (!evaluation.respectsPerTeacherLimit()) {
            throw new IllegalStateException("subject.error.teacher-over-limit");
        }
        if (!evaluation.respectsOtherProgramLimit()) {
            throw new IllegalStateException("subject.error.too-many-other-program");
        }
        // Art. 34(1): both mandatory courses, the generic elective, the five advanced (RC.5).
        if (!evaluation.isComplete()) {
            throw new IllegalStateException("subject.error.incomplete");
        }
    }

    private static mk.ukim.finki.phd.model.common.StudyProgram studyProgram(Application application) {
        return application.getCallStudyProgram().getStudyProgram();
    }

    /** Art. 34(1), with the numbers the study programme carries (V41). */
    private SelectionRules.Structure structureFor(Application application) {
        var program = studyProgram(application);
        Set<Long> mandatory = courses.findByMandatoryTrueAndActiveTrue().stream()
                .map(Course::getId)
                .collect(Collectors.toSet());
        return new SelectionRules.Structure(mandatory,
                program.getGenericElectives(), program.getAdvancedElectives());
    }

    /**
     * The acting user must be this candidate's own proposed mentor, and the
     * candidate must be on the конечна листа.
     */
    private Application requireOwnCandidate(Long applicationId, String mentorUsername) {
        Mentor mentor = requireMentor(mentorUsername);
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        if (!mentor.getId().equals(application.getProposedMentorId())) {
            throw new AccessDeniedException("not this candidate's mentor");
        }
        if (!ACTS_FROM.contains(application.getStatus())) {
            throw new IllegalStateException("subject.error.not-on-final-list");
        }
        return application;
    }

    private Mentor requireMentor(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getMentor() == null) {
            throw new AccessDeniedException("this account is not linked to a mentor record");
        }
        return user.getMentor();
    }

    private SelectionRules.ChosenCourse toRuleView(Course course, Map<Long, Set<Long>> teacherIds) {
        return new SelectionRules.ChosenCourse(
                course.getId(),
                course.getCatalogue(),
                teacherIds.getOrDefault(course.getId(), Set.of()));
    }

    private Semester buildSemester(short number, List<StudentCourseEnrolment> chosen,
                                   Map<Long, List<String>> teacherNames, BigDecimal semesterCap) {
        List<EnrolledSubject> subjects = chosen.stream()
                .filter(e -> e.getSemester() == number)
                .map(e -> new EnrolledSubject(
                        e.getId(),
                        e.getCourse().getId(),
                        e.getCourse().getCode(),
                        e.getCourse().getName(),
                        e.getCourse().getEcts(),
                        e.getCourse().getCatalogue(),
                        e.getCourse().getMandatory(),
                        teacherNames.getOrDefault(e.getCourse().getId(), List.of()),
                        e.isSigned(),
                        e.getSignedBy(),
                        e.getSignedAt()))
                .toList();

        BigDecimal ects = subjects.stream()
                .map(EnrolledSubject::ects)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new Semester(number, subjects, ects, semesterCap);
    }

    /** The four pickers of the student screen, in the elaborate's own order. */
    private List<CourseGroup> buildPickers(Set<Long> alreadyChosen,
                                           List<StudentCourseEnrolment> chosen,
                                           Map<Long, List<String>> teacherNames,
                                           Map<Long, Set<Long>> teacherIds,
                                           SelectionRules.Structure structure) {
        List<SelectionRules.ChosenCourse> current = chosen.stream()
                .map(e -> toRuleView(e.getCourse(), teacherIds))
                .toList();

        record Group(String catalogue, String labelKey) {
        }
        List<Group> groups = List.of(
                new Group(Course.CATALOGUE_CORE, "subject.group.core"),
                new Group(Course.CATALOGUE_GENERIC, "subject.group.generic"),
                new Group(Course.CATALOGUE_KNI, "subject.group.kni"),
                new Group(Course.CATALOGUE_INF, "subject.group.inf"));

        List<CourseGroup> result = new ArrayList<>();
        for (Group g : groups) {
            List<AvailableCourse> offered = courses
                    .findByCatalogueAndActiveTrueOrderByNameAsc(g.catalogue()).stream()
                    .filter(c -> !alreadyChosen.contains(c.getId()))
                    .map(c -> {
                        String reason = SelectionRules.brokenUpperBound(current, toRuleView(c, teacherIds), structure);
                        return new AvailableCourse(
                                c,
                                teacherNames.getOrDefault(c.getId(), List.of()),
                                reason != null,
                                reason);
                    })
                    .toList();
            result.add(new CourseGroup(g.catalogue(), g.labelKey(), offered));
        }
        return result;
    }

    private Map<Long, List<String>> teacherNamesByCourse() {
        Map<Long, List<String>> byCourse = new LinkedHashMap<>();
        for (CourseTeacher ct : courseTeachers.findAll()) {
            byCourse.computeIfAbsent(ct.getCourseId(), k -> new ArrayList<>())
                    .add(ct.getProfessor().displayName());
        }
        byCourse.values().forEach(names -> names.sort(Comparator.naturalOrder()));
        return byCourse;
    }

    private Map<Long, Set<Long>> teacherIdsByCourse() {
        return courseTeachers.findAll().stream()
                .collect(Collectors.groupingBy(CourseTeacher::getCourseId,
                        Collectors.mapping(CourseTeacher::getProfessorId, Collectors.toSet())));
    }
}
