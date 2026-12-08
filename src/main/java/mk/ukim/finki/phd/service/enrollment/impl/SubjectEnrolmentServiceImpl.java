package mk.ukim.finki.phd.service.enrollment.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.CourseTeacher;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseTeacherRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentCourseEnrolmentRepository;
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
import java.util.Set;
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

    /** Табела 6.1: 30 ЕКТС in each of the first two semesters. */
    private static final BigDecimal SEMESTER_ECTS_TARGET = new BigDecimal("30.00");

    private static final List<Short> SEMESTERS_WITH_COURSES = List.of((short) 1, (short) 2);

    private final ApplicationRepository applications;
    private final CourseRepository courses;
    private final CourseTeacherRepository courseTeachers;
    private final StudentCourseEnrolmentRepository enrolments;
    private final AppUserRepository users;

    public SubjectEnrolmentServiceImpl(ApplicationRepository applications, CourseRepository courses,
                                       CourseTeacherRepository courseTeachers,
                                       StudentCourseEnrolmentRepository enrolments,
                                       AppUserRepository users) {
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

        SelectionRules.Evaluation evaluation = SelectionRules.evaluate(
                chosen.stream()
                        .map(e -> toRuleView(e.getCourse(), teacherIds))
                        .toList());

        List<Semester> semesters = SEMESTERS_WITH_COURSES.stream()
                .map(n -> buildSemester(n, chosen, teacherNames))
                .toList();

        Set<Long> alreadyChosen = chosen.stream().map(e -> e.getCourse().getId()).collect(Collectors.toSet());
        List<CourseGroup> available = buildPickers(alreadyChosen, chosen, teacherNames, teacherIds);

        return new SubjectSelection(
                applicationId,
                application.getCandidate().getFirstName() + " " + application.getCandidate().getLastName(),
                application.getApplicationCode(),
                application.getCallStudyProgram().getCall().getAcademicYear(),
                application.getStatus(),
                semesters,
                available,
                evaluation);
    }

    @Override
    @Transactional
    public void addCourse(Long applicationId, Long courseId, short semester, String mentorUsername) {
        Application application = requireOwnCandidate(applicationId, mentorUsername);

        Course course = courses.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("no course " + courseId));

        if (enrolments.findByApplicationIdAndCourseId(applicationId, courseId).isPresent()) {
            throw new IllegalStateException("subject.error.already-chosen");
        }
        if (!course.availableInSemester(semester)) {
            throw new IllegalStateException("subject.error.wrong-semester");
        }

        // Checked here so the mentor gets a named reason; V25 enforces the same
        // bounds in the database, which is what makes them unbypassable.
        Map<Long, Set<Long>> teacherIds = teacherIdsByCourse();
        List<SelectionRules.ChosenCourse> current = enrolments.findForApplication(applicationId).stream()
                .map(e -> toRuleView(e.getCourse(), teacherIds))
                .toList();
        if (SelectionRules.wouldBreakAnUpperBound(current, toRuleView(course, teacherIds))) {
            throw new IllegalStateException("subject.error.rule-broken");
        }

        StudentCourseEnrolment enrolment = new StudentCourseEnrolment();
        enrolment.setApplication(application);
        enrolment.setCourse(course);
        enrolment.setSemester(semester);
        enrolment.setAcademicYear(application.getCallStudyProgram().getCall().getAcademicYear());
        enrolment.setSelectedBy(mentorUsername);
        enrolment.setSelectedAt(Instant.now());
        enrolments.save(enrolment);
    }

    @Override
    @Transactional
    public void removeCourse(Long applicationId, Long courseId, String mentorUsername) {
        requireOwnCandidate(applicationId, mentorUsername);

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
    public void sign(Long enrolmentId, String mentorUsername) {
        StudentCourseEnrolment enrolment = enrolments.findById(enrolmentId)
                .orElseThrow(() -> new IllegalArgumentException("no enrolment " + enrolmentId));
        Long applicationId = enrolment.getApplication().getId();
        requireOwnCandidate(applicationId, mentorUsername);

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
        requireOwnCandidate(applicationId, mentorUsername);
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
        requireOwnCandidate(enrolment.getApplication().getId(), mentorUsername);

        enrolment.setSignedBy(null);
        enrolment.setSignedAt(null);
        enrolments.save(enrolment);
    }

    // ---------------------------------------------------------------------

    /**
     * Rule 1 is a lower bound, so it can only be applied at the moment the choice
     * is closed — signing. Rules 2 and 3 are re-checked here too, since a
     * selection could in principle have been assembled before they existed.
     */
    private void requireRulesSatisfied(Long applicationId) {
        Map<Long, Set<Long>> teacherIds = teacherIdsByCourse();
        SelectionRules.Evaluation evaluation = SelectionRules.evaluate(
                enrolments.findForApplication(applicationId).stream()
                        .map(e -> toRuleView(e.getCourse(), teacherIds))
                        .toList());

        if (!evaluation.hasEnoughTeachers()) {
            throw new IllegalStateException("subject.error.too-few-teachers");
        }
        if (!evaluation.respectsPerTeacherLimit()) {
            throw new IllegalStateException("subject.error.teacher-over-limit");
        }
        if (!evaluation.respectsOtherProgramLimit()) {
            throw new IllegalStateException("subject.error.too-many-other-program");
        }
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
                                   Map<Long, List<String>> teacherNames) {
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

        return new Semester(number, subjects, ects, SEMESTER_ECTS_TARGET);
    }

    /** The four pickers of the student screen, in the elaborate's own order. */
    private List<CourseGroup> buildPickers(Set<Long> alreadyChosen,
                                           List<StudentCourseEnrolment> chosen,
                                           Map<Long, List<String>> teacherNames,
                                           Map<Long, Set<Long>> teacherIds) {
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
                        boolean blocked = SelectionRules.wouldBreakAnUpperBound(current, toRuleView(c, teacherIds));
                        return new AvailableCourse(
                                c,
                                teacherNames.getOrDefault(c.getId(), List.of()),
                                blocked,
                                blocked ? blockedReasonKey(current, c, teacherIds) : null);
                    })
                    .toList();
            result.add(new CourseGroup(g.catalogue(), g.labelKey(), offered));
        }
        return result;
    }

    private String blockedReasonKey(List<SelectionRules.ChosenCourse> current, Course course,
                                    Map<Long, Set<Long>> teacherIds) {
        List<SelectionRules.ChosenCourse> next = new ArrayList<>(current);
        next.add(toRuleView(course, teacherIds));
        SelectionRules.Evaluation e = SelectionRules.evaluate(next);
        if (!e.respectsOtherProgramLimit()) {
            return "subject.error.too-many-other-program";
        }
        return "subject.error.teacher-over-limit";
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
