package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Attempt;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Course;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.NewPayment;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Payment;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Student;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What the служба records in a student file, and what a student reads back from their own:
 * payments (PSF-74) and course results (RC.17b).
 * PostgreSQL decides who may record (V81 {@code student_record_keeper}); this class only tidies the
 * input and acts as the logged-in account.
 */
@Service
@Transactional(readOnly = true)
public class StudentRecordsService {
    private final StudentRecordsRepository records;

    public StudentRecordsService(StudentRecordsRepository records) {
        this.records = records;
    }

    public List<Student> students() {
        return records.students();
    }

    public Student student(long id) {
        return records.student(id).orElseThrow(() -> new IllegalArgumentException("no student " + id));
    }

    public Set<String> keptBy(ActorRole role) {
        return records.keptBy(role.name());
    }

    public List<Payment> payments(long studentId) {
        return records.payments(studentId);
    }

    public List<Payment> myPayments(String username) {
        return records.paymentsOf(username);
    }

    @Transactional
    public void recordPayment(long studentId, NewPayment p, ActorRole role, String username) {
        student(studentId);
        records.actAs(role.name(), username);
        records.recordPayment(studentId, new NewPayment(p.purpose(), p.semester(), blankToNull(p.description()),
                p.amount(), StringUtils.hasText(p.currency()) ? p.currency().strip().toUpperCase(Locale.ROOT) : "MKD",
                p.paidOn(), p.reference() == null ? "" : p.reference().strip()));
    }

    public List<Course> courses(long studentId) {
        return records.courses(studentId);
    }

    /**
     * A course's result, from the signed записник: PASSED with a grade, or NOT_COMPLETED. It decides
     * the open attempt, or starts one; V82 refuses a result that does not follow (Art. 74(2)).
     */
    @Transactional
    public void recordResult(long studentId, long enrolmentId, String outcome, Short grade, String recordRef,
                             ActorRole role, String username) {
        if (!Set.of("PASSED", "NOT_COMPLETED").contains(outcome)) {
            throw new IllegalArgumentException("records.error.result");
        }
        Attempt last = course(studentId, enrolmentId).last();
        Short gradeIfPassed = "PASSED".equals(outcome) ? grade : null;
        String ref = recordRef == null ? null : recordRef.strip();
        records.actAs(role.name(), username);
        if (last != null && "ENROLLED".equals(last.outcome())) {
            records.decide(last.id(), outcome, gradeIfPassed, ref);
        } else {
            records.attempt(enrolmentId, outcome, gradeIfPassed, ref);
        }
    }

    /** Art. 74(2): a subject not completed is enrolled again, in the student's current semester. */
    @Transactional
    public void reenrol(long studentId, long enrolmentId, ActorRole role, String username) {
        course(studentId, enrolmentId);
        records.actAs(role.name(), username);
        records.attempt(enrolmentId, "ENROLLED", null, null);
    }

    /** The subject, only if it is this student's: a forged id from another file is not found. */
    private Course course(long studentId, long enrolmentId) {
        return records.courses(studentId).stream().filter(c -> c.enrolmentId() == enrolmentId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no subject " + enrolmentId + " for student " + studentId));
    }

    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }
}
