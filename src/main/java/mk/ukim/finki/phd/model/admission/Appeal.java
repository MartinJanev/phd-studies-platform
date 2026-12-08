package mk.ukim.finki.phd.model.admission;

import mk.ukim.finki.phd.model.common.Application;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * Приговор (Art. 28). Maps {@code appeal} (V8).
 *
 * <p>The spec requires each приговор to carry иницијална кандидатура, прелиминарен статус,
 * образложение, конечна одлука and датум и носител на одлуката — the fields below, in that
 * order. Идентификатор на кандидат and студиска програма are also required of it, and are
 * reached through {@link #application}; storing them again would denormalise.
 *
 * <p>What the database guarantees, so this class does not re-check it:
 * <ul>
 *   <li>one приговор per application ({@code appeal_application_uq});
 *   <li>{@code preliminaryStatus} may only be PRELIMINARY_REJECTED or INELIGIBLE — reading A
 *       of Art. 28(1), still an open question (see open-regulatory-questions.md #2);
 *   <li>a filed приговор implies the application is already APPEAL_SUBMITTED, and (V16) that
 *       the конкурс's рок за приговор has not passed;
 *   <li>{@code decision} implies {@code decidedBy} and {@code decidedAt}
 *       ({@code appeal_decision_shape_ck}), and once recorded it can never change —
 *       Art. 28(3) makes the совет's ruling конечна, by trigger.
 * </ul>
 */
@Entity
@Table(name = "appeal")
@Getter
@Setter
@NoArgsConstructor
public class Appeal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Иницијална кандидатура. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    /** Тип на приговор: ELIGIBILITY / RANKING / PROCEDURAL / OTHER (FK to appeal_type). */
    @Column(nullable = false, length = 24)
    private String appealTypeCode;

    /** The прелиминарен статус being contested. */
    @Column(nullable = false, length = 32)
    private String preliminaryStatus;

    /** Образложение (Art. 28(2): во писмена форма) — required by the schema, not just the form. */
    @Column(nullable = false, columnDefinition = "text")
    private String rationale;

    @Column(nullable = false)
    private Instant submittedAt = Instant.now();

    /** Конечна одлука: ACCEPTED / REJECTED. Null until the совет rules. */
    @Column(length = 20)
    private String decision;

    @Column(columnDefinition = "text")
    private String decisionRationale;

    /** Носител на одлуката (Art. 28(3)). */
    private String decidedBy;

    private Instant decidedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Appeal that = (Appeal) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
