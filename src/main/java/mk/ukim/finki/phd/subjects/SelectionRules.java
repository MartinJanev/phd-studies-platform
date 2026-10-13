package mk.ukim.finki.phd.subjects;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The four rules the elaborate imposes on a candidate's choice of elective
 * subjects (page 18, under Табела 6.1):
 *
 * <ol>
 *   <li>минимум 3 различни наставници на изборните предмети;</li>
 *   <li>еден наставник на најмногу 2 изборни предмети на еден кандидат;</li>
 *   <li>најмногу 2 изборни предмети од друга студиска програма (Информатика);</li>
 *   <li>ако има такви, Советот на докторски студии го разгледува изборот.</li>
 * </ol>
 *
 * <p>Pure domain code on purpose — no Spring, no database — so the rules can be
 * tested exhaustively without either. The database enforces the same rules in
 * V25; this is what lets the screen explain them before the mentor hits one.
 *
 * <p>Only elective subjects count. The задолжителни of Табела 6.1 are not chosen
 * by anyone, so counting them would distort every rule.
 */
public final class SelectionRules {

    public static final int MIN_DISTINCT_TEACHERS = 3;
    public static final int MAX_COURSES_PER_TEACHER = 2;
    public static final int MAX_FROM_OTHER_PROGRAM = 2;

    private SelectionRules() {
    }

    /**
     * One chosen subject, reduced to just what the rules care about.
     *
     * @param teacherIds every наставник engaged on the course — a course with two
     *                   teachers contributes both, which is what makes rule 1
     *                   satisfiable with fewer than three subjects
     */
    public record ChosenCourse(Long courseId, String catalogue, Set<Long> teacherIds) {

        public boolean isElective() {
            return !"CORE".equals(catalogue);
        }

        public boolean isFromOtherStudyProgram() {
            return "INF".equals(catalogue);
        }
    }

    /**
     * The outcome of evaluating a whole selection.
     *
     * @param distinctTeachers    how many different наставници the electives carry
     * @param teachersOverLimit   наставници appearing on more than two electives
     * @param fromOtherProgram    how many electives come from Информатика
     * @param needsCouncilReview  rule 4 — true as soon as one does
     */
    public record Evaluation(int distinctTeachers,
                             Map<Long, Integer> coursesPerTeacher,
                             List<Long> teachersOverLimit,
                             int fromOtherProgram,
                             int electiveCount,
                             boolean needsCouncilReview) {

        /** Rule 1. A lower bound, so it is only meaningful once the choice is closed. */
        public boolean hasEnoughTeachers() {
            return distinctTeachers >= MIN_DISTINCT_TEACHERS;
        }

        /** Rule 2. */
        public boolean respectsPerTeacherLimit() {
            return teachersOverLimit.isEmpty();
        }

        /** Rule 3. */
        public boolean respectsOtherProgramLimit() {
            return fromOtherProgram <= MAX_FROM_OTHER_PROGRAM;
        }

        /**
         * Whether the mentor may sign. All three hard rules must hold; rule 4 is a
         * review obligation on the Совет, not a bar to signing.
         */
        public boolean canSign() {
            return hasEnoughTeachers() && respectsPerTeacherLimit() && respectsOtherProgramLimit();
        }

        /** How many more different наставници rule 1 still wants. */
        public int teachersStillNeeded() {
            return Math.max(0, MIN_DISTINCT_TEACHERS - distinctTeachers);
        }
    }

    public static Evaluation evaluate(Collection<ChosenCourse> chosen) {
        List<ChosenCourse> electives = chosen.stream().filter(ChosenCourse::isElective).toList();

        Map<Long, Integer> perTeacher = new LinkedHashMap<>();
        Set<Long> distinct = new LinkedHashSet<>();
        for (ChosenCourse c : electives) {
            for (Long teacher : c.teacherIds()) {
                distinct.add(teacher);
                perTeacher.merge(teacher, 1, Integer::sum);
            }
        }

        List<Long> over = perTeacher.entrySet().stream()
                .filter(e -> e.getValue() > MAX_COURSES_PER_TEACHER)
                .map(Map.Entry::getKey)
                .toList();

        int fromOther = (int) electives.stream().filter(ChosenCourse::isFromOtherStudyProgram).count();

        return new Evaluation(distinct.size(), Map.copyOf(perTeacher), over,
                fromOther, electives.size(), fromOther > 0);
    }

    /**
     * Whether adding one more subject would break an upper-bound rule. Lets the
     * screen grey out a choice instead of letting the database reject it.
     */
    public static boolean wouldBreakAnUpperBound(Collection<ChosenCourse> current, ChosenCourse candidate) {
        if (!candidate.isElective()) {
            return false;
        }
        var next = new java.util.ArrayList<>(current);
        next.add(candidate);
        Evaluation e = evaluate(next);
        return !e.respectsPerTeacherLimit() || !e.respectsOtherProgramLimit();
    }
}
