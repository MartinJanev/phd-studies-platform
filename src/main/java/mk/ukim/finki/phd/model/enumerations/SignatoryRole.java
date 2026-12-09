package mk.ukim.finki.phd.model.enumerations;

import java.util.Optional;

/**
 * The three parties who sign a договор за студирање (Art. 32(2)).
 *
 * <p>These are <em>not</em> {@link ActorRole} values. The schema stores {@code HEAD}, not
 * координатор, because раководител vs координатор is still open
 * (open-regulatory-questions.md #4). Mapping an acting user onto a signatory is
 * {@link #forActor(ActorRole)} — change that method if the professor settles the
 * question. DEAN is the one signatory that is also an ActorRole (V42, RC.2): Art. 32(2) names
 * the декан, and nobody else may sign in their place.
 */
public enum SignatoryRole {
    STUDENT,
    HEAD,
    DEAN;

    /**
     * Which Art. 32(2) signature this actor may affix, if any.
     *
     * <ul>
     *   <li>{@code CANDIDATE} → student (the one party the regulation names unambiguously);
     *   <li>{@code COORDINATOR} → head — the spec names the координатор, Art. 32(2) the
     *       раководител; we store HEAD and let the audit trail record who actually signed;
     *   <li>{@code DEAN} → dean, and no one else. The служба and the administrator used to
     *       stand in, so the records showed a dean's signature the dean never gave (RC.2).
     *       V42 refuses it in the database too.
     * </ul>
     */
    public static Optional<SignatoryRole> forActor(ActorRole role) {
        if (role == null) {
            return Optional.empty();
        }
        return switch (role) {
            case CANDIDATE -> Optional.of(STUDENT);
            case COORDINATOR -> Optional.of(HEAD);
            case DEAN -> Optional.of(DEAN);
            default -> Optional.empty();
        };
    }
}
