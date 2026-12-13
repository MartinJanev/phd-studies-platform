package mk.ukim.finki.phd.model.enumerations;

/**
 * Why a student's file needs a person to look at it (RC.15). These conditions arise by
 * themselves; what follows from them is recorded by a person, so this only points. Labels are
 * {@code studentAttention.<NAME>} and {@code studentAttention.<NAME>.hint}.
 */
public enum StudentAttention {
    /** Art. 76(2): the рок ran out and the status has not been ended. */
    DEADLINE_EXPIRED,
    /** Art. 76(3): an extension can be given only before the рок runs out, and that is near. */
    DEADLINE_NEAR,
    /** Art. 78(3)–(4): the мирување was to end more than 15 days ago and was not reactivated. */
    HOLD_NOT_REACTIVATED,
    /** Art. 79(1): no new semester recorded for more than three semesters. */
    NO_NEW_SEMESTER
}
