package mk.ukim.finki.phd.model.enumerations;

/** Why a student's status ended. {@link #name()} is {@code doctoral_student.ended_reason} (V35). */
public enum StudentEndReason {
    /** Art. 76(2): the рок for completing the studies ran out. */
    DEADLINE_EXPIRED,
    /** Art. 78(4): the мирување was not reactivated and no semester was enrolled. */
    NOT_REACTIVATED,
    /**
     * Art. 86(1): under the Закон за високото образование. A voluntary withdrawal is recorded
     * here too — the Правилник does not name one — so this reason always needs a note.
     */
    BY_LAW
}
