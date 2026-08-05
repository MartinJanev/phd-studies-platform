package mk.ukim.finki.phd.eligibility;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * The configurable eligibility thresholds for a programme within a конкурс (mirrors the
 * relevant columns of {@code call_study_program}, V1). Every number the Правилник states
 * is configured here, never hardcoded in the rules (Art. 23(2) lets the council vary them).
 *
 * @param ectsMin           minimum ECTS across cycles I+II combined (Art. 21: 300)
 * @param ectsMinIntegrated minimum ECTS for integrated studies (Art. 21: 360)
 * @param gpaMin            minimum GPA per cycle (Art. 21: 8.00)
 * @param gpaMinException   the Art. 21 exception floor (7.50), or empty if the programme
 *                          grants no exception
 * @param englishLevelMin   minimum English level, e.g. "B2"
 */
public record ProgrammeThresholds(
        BigDecimal ectsMin,
        BigDecimal ectsMinIntegrated,
        BigDecimal gpaMin,
        Optional<BigDecimal> gpaMinException,
        String englishLevelMin) {

    public ProgrammeThresholds {
        Objects.requireNonNull(ectsMin, "ectsMin");
        Objects.requireNonNull(ectsMinIntegrated, "ectsMinIntegrated");
        Objects.requireNonNull(gpaMin, "gpaMin");
        Objects.requireNonNull(gpaMinException, "gpaMinException");
        Objects.requireNonNull(englishLevelMin, "englishLevelMin");
        gpaMinException.ifPresent(ex -> {
            if (ex.compareTo(gpaMin) > 0) {
                throw new IllegalArgumentException(
                        "exception floor " + ex + " cannot exceed gpaMin " + gpaMin);
            }
        });
    }
}
