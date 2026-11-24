package mk.ukim.finki.phd.eligibility;

import java.math.BigDecimal;
import java.util.Objects;
import mk.ukim.finki.phd.model.enumerations.StudyKind;

/**
 * One completed prior study. A pure value object (mirrors a {@code prior_education}
 * row, V1) — no JPA, no framework.
 *
 * @param kind            what kind of study
 * @param ects            ECTS credits earned (≥ 0)
 * @param gpa             average grade on the UKIM 5–10 scale
 * @param taughtInEnglish whether the programme was taught in English (a U3 proof route)
 */
public record PriorStudy(StudyKind kind, BigDecimal ects, BigDecimal gpa, boolean taughtInEnglish) {

    public PriorStudy {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(ects, "ects");
        Objects.requireNonNull(gpa, "gpa");
        if (ects.signum() < 0) {
            throw new IllegalArgumentException("ects must be >= 0, was " + ects);
        }
    }
}
