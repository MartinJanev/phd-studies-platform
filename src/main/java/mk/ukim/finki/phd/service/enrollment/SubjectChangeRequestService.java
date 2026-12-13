package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import mk.ukim.finki.phd.model.enrollment.SubjectChangeRequest;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * RC.13b, Art. 37(3)-(4): the молба for changing subjects after enrollment. The student or
 * their mentor files it (open question #21); the совет на студиската програма decides.
 * The mentor then applies the approved changes through subject enrolment.
 */
public interface SubjectChangeRequestService {

    /** What the filing screen shows. The actor is the student or the student's mentor. */
    ChangeForm form(Long applicationId, String username);

    /** The enrolled application of the logged-in student, if any. */
    Optional<Long> enrolledApplicationOf(String username);

    Long file(Long applicationId, String rationale, String feeReference,
              List<Long> dropCourseIds, List<Long> addCourseIds, ActorRole role, String username);

    List<SubjectChangeRequest> awaitingDecision();

    List<SubjectChangeRequest> decided();

    SubjectChangeRequest forDecision(Long requestId);

    /** Art. 37(4): the decision, with its reasons. The database accepts it from the совет only. */
    void decide(Long requestId, boolean approve, String rationale, ActorRole role, String username);

    record ChangeForm(Application application, List<StudentCourseEnrolment> signed, List<Course> addable,
                      List<SubjectChangeRequest> requests, Map<Long, Short> chosenSemesters) {}
}
