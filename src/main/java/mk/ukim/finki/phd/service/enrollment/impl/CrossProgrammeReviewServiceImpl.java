package mk.ukim.finki.phd.service.enrollment.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.CourseTeacher;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview.Outcome;
import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseTeacherRepository;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository.OpenCase;
import mk.ukim.finki.phd.repository.enrollment.StudentCourseEnrolmentRepository;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import mk.ukim.finki.phd.service.enrollment.CrossProgrammeReviewService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CrossProgrammeReviewServiceImpl implements CrossProgrammeReviewService {

    private final CrossProgrammeReviewRepository reviews;
    private final ApplicationRepository applications;
    private final StudentCourseEnrolmentRepository enrolments;
    private final CourseTeacherRepository courseTeachers;
    private final ProgrammeAccess access;

    @PersistenceContext
    private EntityManager em;

    public CrossProgrammeReviewServiceImpl(CrossProgrammeReviewRepository reviews, ApplicationRepository applications,
                                           StudentCourseEnrolmentRepository enrolments,
                                           CourseTeacherRepository courseTeachers, ProgrammeAccess access) {
        this.reviews = reviews;
        this.applications = applications;
        this.enrolments = enrolments;
        this.courseTeachers = courseTeachers;
        this.access = access;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenCase> awaiting(ActorRole role, String username) {
        ProgrammeScope scope = access.scopeOf(role, username);
        return reviews.findOpenCases().stream().filter(c -> scope.covers(c.getStudyProgramId())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CrossProgrammeReview> reviewed(ActorRole role, String username) {
        ProgrammeScope scope = access.scopeOf(role, username);
        return reviews.findAllForDisplay().stream()
                .filter(r -> scope.covers(r.getApplication().getCallStudyProgram().getStudyProgram().getId()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Detail detail(Long applicationId, ActorRole role, String username) {
        Application application = require(applicationId, role, username);
        List<StudentCourseEnrolment> electives = electives(applicationId);
        Map<Long, List<String>> teachers = teacherNames(electives);
        return new Detail(application, reviews.isOpen(applicationId),
                electives.stream().map(e -> {
                    Course c = e.getCourse();
                    return new Elective(c.getId(), c.displayName(), c.getScienceArea(), e.getSemester(), c.getEcts(),
                            teachers.getOrDefault(c.getId(), List.of()), c.fromOtherStudyProgram(), e.isSigned());
                }).sorted(Comparator.comparing(Elective::fromOtherProgramme).reversed()).toList(),
                reviews.findForApplication(applicationId));
    }

    @Override
    @Transactional
    public void record(Long applicationId, Outcome outcome, String note, List<Long> seenCourseIds,
                       ActorRole role, String username) {
        Application application = require(applicationId, role, username);
        if (outcome == Outcome.MEASURES && !StringUtils.hasText(note)) {
            throw new IllegalArgumentException("crossReview.error.measuresRequired");
        }
        // The lock the mentor's edits take too, so what is compared here is what gets recorded.
        em.createNativeQuery("SELECT id FROM application WHERE id = ?1 FOR NO KEY UPDATE")
                .setParameter(1, applicationId).getResultList();
        if (!reviews.isOpen(applicationId)) {
            throw new IllegalStateException("crossReview.error.notOpen");
        }
        Set<Long> chosen = electives(applicationId).stream().map(e -> e.getCourse().getId()).collect(Collectors.toSet());
        if (!chosen.equals(new HashSet<>(seenCourseIds == null ? List.of() : seenCourseIds))) {
            throw new IllegalStateException("crossReview.error.changed");
        }

        // V72 accepts a review from the совет only; it reads the acting role.
        em.createNativeQuery("SELECT set_config('app.actor_role', ?1, true)")
                .setFlushMode(FlushModeType.COMMIT).setParameter(1, role.name()).getSingleResult();
        CrossProgrammeReview review = new CrossProgrammeReview();
        review.setApplication(application);
        review.setOutcome(outcome.name());
        review.setNote(StringUtils.hasText(note) ? note.strip() : null);
        review.setReviewedBy(username);
        reviews.saveAndFlush(review);
    }

    private Application require(Long applicationId, ActorRole role, String username) {
        Application application = applications.findByIdForDisplay(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("crossReview.error.noApplication"));
        access.require(role, username, application);
        return application;
    }

    /** As V72's snapshot takes them: everything chosen, without the mandatory subjects. */
    private List<StudentCourseEnrolment> electives(Long applicationId) {
        return enrolments.findForApplication(applicationId).stream()
                .filter(e -> !Course.CATALOGUE_CORE.equals(e.getCourse().getCatalogue()))
                .toList();
    }

    private Map<Long, List<String>> teacherNames(List<StudentCourseEnrolment> electives) {
        List<Long> ids = electives.stream().map(e -> e.getCourse().getId()).toList();
        return courseTeachers.findByCourseIdIn(ids).stream()
                .collect(Collectors.groupingBy(CourseTeacher::getCourseId,
                        Collectors.mapping(t -> t.getProfessor().displayName(),
                                Collectors.collectingAndThen(Collectors.toList(), l -> l.stream().sorted().toList()))));
    }
}
