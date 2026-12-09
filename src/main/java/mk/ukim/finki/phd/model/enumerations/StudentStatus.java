package mk.ukim.finki.phd.model.enumerations;

/**
 * The status of a doctoral student after enrollment. {@link #name()} is the value of
 * {@code doctoral_student.academic_status} (V6, V35).
 */
public enum StudentStatus {
    /** Studying. The Art. 76 clock runs. */
    ENROLLED_DOCTORAL,
    /** Мирување, Art. 77–78: by decision of the совет. The clock is stopped. */
    ON_HOLD,
    /** Прекин, Art. 79: deemed, not requested. The clock keeps running; the student may continue. */
    INTERRUPTED,
    /** Престанок, Art. 86. Terminal — the person may only apply again (Art. 76(4)). */
    ENDED
}
