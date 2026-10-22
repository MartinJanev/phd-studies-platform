package mk.ukim.finki.phd.model.enumerations;

/**
 * Kind of a completed prior study. Mirrors {@code prior_education.kind} in the schema
 * (V1). The distinctions matter to U1 (Art. 21): how ECTS is counted differs by kind.
 */
public enum StudyKind {
    FIRST_CYCLE,
    SECOND_CYCLE,
    INTEGRATED,
    OLD_SYSTEM_POSTGRADUATE,
    REGULATED_PROFESSION,
    SPECIALIST
}
