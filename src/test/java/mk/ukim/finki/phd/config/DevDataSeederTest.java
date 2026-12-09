package mk.ukim.finki.phd.config;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The demo конкурс must be seedable on any day. Its dates used to be fixed, so a fresh
 * database after the submission deadline refused Ана's application and the app would not
 * boot with the {@code dev} profile.
 */
class DevDataSeederTest {

    @Test
    void the_demo_timeline_satisfies_the_schema_on_any_day() {
        for (LocalDate today : new LocalDate[]{
                LocalDate.of(2026, 10, 20), LocalDate.of(2027, 1, 1),
                LocalDate.of(2027, 6, 1), LocalDate.of(2031, 9, 30)}) {
            var t = DevDataSeeder.timeline(today);

            // call_published_5_months_ck (Art. 20(4))
            assertThat(t.publishedOn()).isBeforeOrEqualTo(t.teachingStartsOn().minusMonths(5));
            // call_deadline_order_ck
            assertThat(t.submissionDeadline()).isBefore(t.preliminaryListDate());
            assertThat(t.preliminaryListDate()).isBefore(t.appealDeadline());
            assertThat(t.appealDeadline()).isBefore(t.appealDecisionDeadline());
            // call_appeal_decision_deadline_ck (V46): decided no later than the конечна листа
            assertThat(t.appealDecisionDeadline()).isBeforeOrEqualTo(t.finalListDate());
            assertThat(t.appealDeadline()).isBefore(t.finalListDate());
            // call_appeal_decision_deadline_ck (Art. 30, V46)
            assertThat(t.appealDeadline()).isBefore(t.appealDecisionDeadline());
            assertThat(t.appealDecisionDeadline()).isBeforeOrEqualTo(t.finalListDate());
            assertThat(t.finalListDate()).isBefore(t.enrollmentDeadline());
            // V1 submission window: Ана's application is on time
            assertThat(t.submittedAt()).isBeforeOrEqualTo(t.submissionDeadline());
            // the demo stays usable: candidates can still apply, Ана can still enrol (V17)
            assertThat(t.submissionDeadline()).isAfter(today.atStartOfDay(ZoneOffset.UTC).toInstant());
            assertThat(t.enrollmentDeadline()).isAfter(today.atStartOfDay(ZoneOffset.UTC).toInstant());
            assertThat(t.academicYear()).matches("\\d{4}/\\d{4}");
        }
    }
}
