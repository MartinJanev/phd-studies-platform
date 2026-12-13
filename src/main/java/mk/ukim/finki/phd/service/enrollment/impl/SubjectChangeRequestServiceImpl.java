package mk.ukim.finki.phd.service.enrollment.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import mk.ukim.finki.phd.model.enrollment.SubjectChangeRequest;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.enrollment.CourseRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentCourseEnrolmentRepository;
import mk.ukim.finki.phd.repository.enrollment.SubjectChangeRequestRepository;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class SubjectChangeRequestServiceImpl implements SubjectChangeRequestService {

    private final SubjectChangeRequestRepository requests;
    private final ApplicationRepository applications;
    private final StudentCourseEnrolmentRepository enrolments;
    private final CourseRepository courses;
    private final AppUserRepository users;
    private final DoctoralStudentRepository students;

    @PersistenceContext
    private EntityManager em;

    public SubjectChangeRequestServiceImpl(SubjectChangeRequestRepository requests, ApplicationRepository applications,
                                           StudentCourseEnrolmentRepository enrolments, CourseRepository courses,
                                           AppUserRepository users, DoctoralStudentRepository students) {
        this.requests = requests;
        this.applications = applications;
        this.enrolments = enrolments;
        this.courses = courses;
        this.users = users;
        this.students = students;
    }

    @Override
    @Transactional(readOnly = true)
    public ChangeForm form(Long applicationId, String username) {
        Application application = requireParty(applicationId, username);
        org.hibernate.Hibernate.initialize(application.getCandidate());   // the screen names the student
        List<StudentCourseEnrolment> chosen = enrolments.findForApplication(applicationId);
        Map<Long, Short> semesters = chosen.stream()
                .collect(Collectors.toMap(e -> e.getCourse().getId(), StudentCourseEnrolment::getSemester));
        return new ChangeForm(application,
                chosen.stream().filter(StudentCourseEnrolment::isSigned).toList(),
                courses.findByActiveTrueOrderByNameAsc().stream()
                        .filter(c -> !semesters.containsKey(c.getId())).toList(),
                requests.findForApplication(applicationId), semesters);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> enrolledApplicationOf(String username) {
        return users.findByUsernameIgnoreCase(username).map(AppUser::getCandidate)
                .flatMap(c -> students.findForCandidate(c.getId()).stream().findFirst())
                .map(s -> s.getApplication().getId());
    }

    @Override
    @Transactional
    public Long file(Long applicationId, String rationale, String feeReference,
                     List<Long> dropCourseIds, List<Long> addCourseIds, ActorRole role, String username) {
        Application application = requireParty(applicationId, username);
        if (!StringUtils.hasText(rationale)) {
            throw new IllegalArgumentException("subjectChange.error.rationaleRequired");
        }
        List<Long> drops = dropCourseIds == null ? List.of() : dropCourseIds;
        List<Long> adds = addCourseIds == null ? List.of() : addCourseIds;
        if (drops.isEmpty() && adds.isEmpty()) {
            throw new IllegalArgumentException("subjectChange.error.noSubjects");
        }
        SubjectChangeRequest r = new SubjectChangeRequest();
        r.setApplication(application);
        r.setRequestedByRole(role.name());
        r.setRequestedBy(username);
        r.setRationale(rationale.strip());
        r.setFeeReference(StringUtils.hasText(feeReference) ? feeReference.strip() : null);
        drops.forEach(id -> r.addItem(course(id), "DROP"));
        adds.forEach(id -> r.addItem(course(id), "ADD"));
        return requests.saveAndFlush(r).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SubjectChangeRequest> awaitingDecision() {
        return requests.findByDecided(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SubjectChangeRequest> decided() {
        return requests.findByDecided(true);
    }

    @Override
    @Transactional(readOnly = true)
    public SubjectChangeRequest forDecision(Long requestId) {
        return requests.findForDisplay(requestId)
                .orElseThrow(() -> new IllegalArgumentException("subjectChange.error.noRequest"));
    }

    @Override
    @Transactional
    public void decide(Long requestId, boolean approve, String rationale, ActorRole role, String username) {
        SubjectChangeRequest r = forDecision(requestId);
        if (r.isDecided()) {
            throw new IllegalStateException("subjectChange.error.decided");
        }
        if (!StringUtils.hasText(rationale)) {
            throw new IllegalArgumentException("subjectChange.error.decisionRationaleRequired");
        }
        // V63 accepts the decision from the совет only; it reads the acting role.
        em.createNativeQuery("SELECT set_config('app.actor_role', ?1, true)")
                .setFlushMode(FlushModeType.COMMIT).setParameter(1, role.name()).getSingleResult();
        r.setDecision(approve ? "APPROVED" : "REJECTED");
        r.setDecisionRationale(rationale.strip());
        r.setDecidedBy(username);
        r.setDecidedAt(Instant.now());
        requests.saveAndFlush(r);
    }

    private Course course(Long id) {
        return courses.findById(id).orElseThrow(() -> new IllegalArgumentException("subjectChange.error.noCourse"));
    }

    /** The student themself, or the mentor they were admitted under (Art. 37(1)). */
    private Application requireParty(Long applicationId, String username) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("subjectChange.error.noApplication"));
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        boolean student = user.getCandidate() != null
                && Objects.equals(user.getCandidate().getId(), application.getCandidate().getId());
        boolean mentor = user.getMentor() != null
                && Objects.equals(user.getMentor().getId(), application.getProposedMentorId());
        if (!student && !mentor) {
            throw new AccessDeniedException("neither the student nor their mentor");
        }
        if (!"ENROLLED".equals(application.getStatus())) {
            throw new IllegalStateException("subjectChange.error.notEnrolled");
        }
        return application;
    }
}
