package mk.ukim.finki.phd.model.enumerations;

import java.util.Optional;

/**
 * The three parties who sign a договор за студирање (Art. 32(2)).
 *
 * <p>These are <em>not</em> {@link ActorRole} values. The schema stores {@code HEAD}, not
 * координатор, because раководител vs координатор is still open
 * (open-regulatory-questions.md #4). Mapping an acting user onto a signatory is
 * {@link #forActor(ActorRole)} — change that method if the professor settles the
 * question; do not invent a fourth ActorRole.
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
     *   <li>{@code ADMIN_OFFICE} and {@code SYSTEM_ADMIN} → dean. There is no dean
     *       {@link ActorRole}; the служба (and the demo admin) stand in until one exists.
     *       Cheap to reverse: one mapping, no schema change.
     * </ul>
     */
    public static Optional<SignatoryRole> forActor(ActorRole role) {
        if (role == null) {
            return Optional.empty();
        }
        return switch (role) {
            case CANDIDATE -> Optional.of(STUDENT);
            case COORDINATOR -> Optional.of(HEAD);
            case ADMIN_OFFICE, SYSTEM_ADMIN -> Optional.of(DEAN);
            default -> Optional.empty();
        };
    }
}
