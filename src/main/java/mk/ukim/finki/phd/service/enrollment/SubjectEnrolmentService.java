package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.subjects.SelectionRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The mentor picks a candidate's subjects for a semester and signs them — the
 * mentor's side of the FINKI student enrolment screen, including its
 * {@code Потпис} column.
 *
 * <p>Structure from the elaborate, Табела 6.1: semester I is two задолжителни
 * plus four изборни, semester II is two изборни, 30 ЕКТС each. Semesters III–VI
 * carry activities only and are out of scope.
 *
 * <p>Every method is authorised the same way: the acting user must be the
 * candidate's own proposed mentor, and the application must be on the конечна
 * листа. The database enforces the status gate too (V24), so neither can be
 * routed around.
 */
public interface SubjectEnrolmentService {

    /** Everything the selection screen renders for one candidate. */
    SubjectSelection selectionFor(Long applicationId, String mentorUsername);

    /** Add a subject to the candidate's semester. Refused if a rule or the gate says no. */
    void addCourse(Long applicationId, Long courseId, short semester, String mentorUsername);

    /** Remove an unsigned subject. A signed one must have its signature withdrawn first. */
    void removeCourse(Long applicationId, Long courseId, String mentorUsername);

    /** Apply every approved drop and add together. Semesters follow the request's ADD items. */
    void applyApprovedChange(Long applicationId, Long requestId, List<Short> semesters, String mentorUsername);

    /** Потпис on one subject. Refused while the selection breaks a rule. */
    void sign(Long enrolmentId, String mentorUsername);

    /** Withdraw a signature, which unfreezes the row. */
    void withdrawSignature(Long enrolmentId, String mentorUsername);

    /** Sign every still-unsigned subject in one act. */
    void signAll(Long applicationId, String mentorUsername);

    /**
     * The screen's view model.
     *
     * @param semesters   one entry per semester that carries courses (I and II)
     * @param available   courses not yet chosen, grouped by catalogue for the pickers
     * @param rules       the elaborate's four rules, evaluated over the whole selection
     * @param councilReview the совет's review that covers this selection (rule 4); null while
     *                    there is none, whether or not one is needed
     */
    record SubjectSelection(Long applicationId,
                            String candidateName,
                            String applicationCode,
                            String academicYear,
                            String status,
                            List<Semester> semesters,
                            List<CourseGroup> available,
                            SelectionRules.Evaluation rules,
                            boolean frozen,
                            CrossProgrammeReview councilReview) {

        public boolean anySigned() {
            return semesters.stream().flatMap(s -> s.subjects().stream()).anyMatch(EnrolledSubject::signed);
        }

        public boolean anyUnsigned() {
            return semesters.stream().flatMap(s -> s.subjects().stream()).anyMatch(s -> !s.signed());
        }
    }

    /** One semester's worth of chosen subjects, with its ЕКТС total against the target. */
    record Semester(short number, List<EnrolledSubject> subjects, BigDecimal ects, BigDecimal ectsTarget) {

        public boolean complete() {
            return ects.compareTo(ectsTarget) >= 0;
        }
    }

    /**
     * One row of the Запишани предмети table.
     *
     * @param teachers the Професор column — a course may have several
     */
    record EnrolledSubject(Long enrolmentId,
                           Long courseId,
                           String code,
                           String name,
                           BigDecimal ects,
                           String catalogue,
                           boolean mandatory,
                           List<String> teachers,
                           boolean signed,
                           String signedBy,
                           Instant signedAt) {
    }

    /**
     * A picker group. {@code blocked} marks courses that would break an upper-bound
     * rule, so the screen can explain the refusal rather than let the database
     * produce it.
     */
    record CourseGroup(String catalogue, String labelKey, List<AvailableCourse> courses) {
    }

    record AvailableCourse(Course course, List<String> teachers, boolean blocked, String blockedReasonKey) {
    }
}
