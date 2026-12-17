package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository;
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
 * What the служба records in a student file, and what a student reads back from their own (PSF-74).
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

    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }
}
