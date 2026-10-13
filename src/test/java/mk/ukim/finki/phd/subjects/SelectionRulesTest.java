package mk.ukim.finki.phd.subjects;

import mk.ukim.finki.phd.subjects.SelectionRules.ChosenCourse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The elaborate's four subject-selection rules (p.18). Pure domain, no Spring and
 * no database — the same rules are enforced again in V25, and
 * {@code SubjectSelectionConstraintsTest} proves the database fires.
 */
class SelectionRulesTest {

    private static ChosenCourse kni(long id, Long... teachers) {
        return new ChosenCourse(id, "KNI", Set.of(teachers));
    }

    private static ChosenCourse inf(long id, Long... teachers) {
        return new ChosenCourse(id, "INF", Set.of(teachers));
    }

    private static ChosenCourse core(long id, Long... teachers) {
        return new ChosenCourse(id, "CORE", Set.of(teachers));
    }

    @Nested
    @DisplayName("Rule 1 — минимум 3 различни наставници")
    class MinimumThreeTeachers {

        @Test
        void three_distinct_teachers_across_three_courses_is_enough() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 20L), kni(3, 30L)));

            assertThat(e.distinctTeachers()).isEqualTo(3);
            assertThat(e.hasEnoughTeachers()).isTrue();
            assertThat(e.canSign()).isTrue();
        }

        @Test
        void two_courses_can_satisfy_it_when_a_course_has_two_teachers() {
            // The rule counts teachers, not courses — several courses in the
            // elaborate are shared 50/50, so three teachers over two courses is legal.
            var e = SelectionRules.evaluate(List.of(kni(1, 10L, 20L), kni(2, 30L)));

            assertThat(e.distinctTeachers()).isEqualTo(3);
            assertThat(e.hasEnoughTeachers()).isTrue();
        }

        @Test
        void two_distinct_teachers_is_not_enough_and_blocks_signing() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 20L)));

            assertThat(e.distinctTeachers()).isEqualTo(2);
            assertThat(e.hasEnoughTeachers()).isFalse();
            assertThat(e.teachersStillNeeded()).isEqualTo(1);
            assertThat(e.canSign()).isFalse();
        }

        @Test
        void the_same_teacher_on_two_courses_counts_once() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 10L), kni(3, 20L)));

            assertThat(e.distinctTeachers()).isEqualTo(2);
            assertThat(e.hasEnoughTeachers()).isFalse();
        }

        @Test
        void an_empty_selection_has_no_teachers_and_cannot_be_signed() {
            var e = SelectionRules.evaluate(List.of());

            assertThat(e.distinctTeachers()).isZero();
            assertThat(e.canSign()).isFalse();
            assertThat(e.teachersStillNeeded()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Rule 2 — еден наставник на најмногу 2 изборни предмети")
    class PerTeacherLimit {

        @Test
        void two_courses_for_one_teacher_is_allowed() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 10L), kni(3, 20L), kni(4, 30L)));

            assertThat(e.coursesPerTeacher()).containsEntry(10L, 2);
            assertThat(e.respectsPerTeacherLimit()).isTrue();
            assertThat(e.canSign()).isTrue();
        }

        @Test
        void a_third_course_for_the_same_teacher_breaks_it() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 10L), kni(3, 10L), kni(4, 20L), kni(5, 30L)));

            assertThat(e.teachersOverLimit()).containsExactly(10L);
            assertThat(e.respectsPerTeacherLimit()).isFalse();
            assertThat(e.canSign()).isFalse();
        }

        @Test
        void adding_a_third_course_for_a_teacher_is_flagged_before_it_happens() {
            var current = List.of(kni(1, 10L), kni(2, 10L));

            assertThat(SelectionRules.wouldBreakAnUpperBound(current, kni(3, 10L))).isTrue();
            assertThat(SelectionRules.wouldBreakAnUpperBound(current, kni(3, 20L))).isFalse();
        }
    }

    @Nested
    @DisplayName("Rule 3 — најмногу 2 предмети од друга студиска програма")
    class OtherProgramLimit {

        @Test
        void two_from_the_other_programme_is_allowed() {
            var e = SelectionRules.evaluate(List.of(inf(1, 10L), inf(2, 20L), kni(3, 30L)));

            assertThat(e.fromOtherProgram()).isEqualTo(2);
            assertThat(e.respectsOtherProgramLimit()).isTrue();
            assertThat(e.canSign()).isTrue();
        }

        @Test
        void a_third_one_breaks_it() {
            var e = SelectionRules.evaluate(List.of(inf(1, 10L), inf(2, 20L), inf(3, 30L)));

            assertThat(e.fromOtherProgram()).isEqualTo(3);
            assertThat(e.respectsOtherProgramLimit()).isFalse();
            assertThat(e.canSign()).isFalse();
        }

        @Test
        void adding_a_third_one_is_flagged_before_it_happens() {
            var current = List.of(inf(1, 10L), inf(2, 20L));

            assertThat(SelectionRules.wouldBreakAnUpperBound(current, inf(3, 30L))).isTrue();
            assertThat(SelectionRules.wouldBreakAnUpperBound(current, kni(3, 30L))).isFalse();
        }
    }

    @Nested
    @DisplayName("Rule 4 — Советот го разгледува изборот")
    class CouncilReview {

        @Test
        void one_course_from_the_other_programme_is_enough_to_trigger_review() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 20L), inf(3, 30L)));

            assertThat(e.needsCouncilReview()).isTrue();
            // It is a review obligation, not a bar — signing stays possible.
            assertThat(e.canSign()).isTrue();
        }

        @Test
        void a_selection_wholly_from_the_programme_needs_no_review() {
            var e = SelectionRules.evaluate(List.of(kni(1, 10L), kni(2, 20L), kni(3, 30L)));

            assertThat(e.needsCouncilReview()).isFalse();
        }
    }

    @Nested
    @DisplayName("Задолжителни предмети are outside every rule")
    class MandatorySubjectsAreNotCounted {

        @Test
        void core_subjects_do_not_contribute_teachers() {
            // ДОК-Г1/Г2 are not chosen by anyone, so counting their teachers would let a
            // selection satisfy rule 1 without any real choice having been made.
            var e = SelectionRules.evaluate(List.of(core(1, 10L), core(2, 20L), kni(3, 30L)));

            assertThat(e.electiveCount()).isEqualTo(1);
            assertThat(e.distinctTeachers()).isEqualTo(1);
            assertThat(e.hasEnoughTeachers()).isFalse();
        }

        @Test
        void a_core_subject_can_never_break_an_upper_bound() {
            var current = List.of(kni(1, 10L), kni(2, 10L));

            assertThat(SelectionRules.wouldBreakAnUpperBound(current, core(3, 10L))).isFalse();
        }
    }
}
