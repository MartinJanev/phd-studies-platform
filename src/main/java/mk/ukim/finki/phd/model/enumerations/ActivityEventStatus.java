package mk.ukim.finki.phd.model.enumerations;

/**
 * Lifecycle of an Art. 42 event (V59, diagram A.1). Which moves are legal, and for whom, is
 * the database's {@code activity_event_allowed_transition}, not this enum.
 */
public enum ActivityEventStatus {
    DRAFT,
    OPEN,
    CLOSED,
    SCHEDULED,
    PUBLISHED,
    HELD,
    ARCHIVED
}
