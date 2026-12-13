package mk.ukim.finki.phd.service.common.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class ApplicationTransitionServiceImpl implements ApplicationTransitionService {

    private final ApplicationRepository applications;

    /**
     * The actor settings MUST be issued on the same connection as the UPDATE, or the
     * guard sees no actor and rejects the move. Using the EntityManager guarantees that:
     * a JdbcTemplate can be handed a different pooled connection, because Hibernate
     * acquires its connection lazily and Spring may not have bound one at transaction
     * start.
     */
    @PersistenceContext
    private EntityManager em;

    public ApplicationTransitionServiceImpl(ApplicationRepository applications) {
        this.applications = applications;
    }

    /**
     * REQUIRED propagation is deliberate: {@code set_config(..., is_local => true)} is
     * scoped to the surrounding transaction. Without one the settings would be discarded
     * before the UPDATE and the guard would reject the move for having no actor.
     *
     * <p>Both public overloads are annotated and delegate to a private worker — never to
     * each other. A public method calling its sibling would bypass the proxy and lose
     * the transaction (see the interface javadoc).
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void transition(Long applicationId,
                           ApplicationStatus toStatus,
                           ActorRole role,
                           String actorUser,
                           RejectionReason reason,
                           String note) {
        doTransition(applicationId, toStatus, role, actorUser, reason, note);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void transition(Long applicationId, ApplicationStatus toStatus, ActorRole role, String actorUser) {
        doTransition(applicationId, toStatus, role, actorUser, null, null);
    }

    private void doTransition(Long applicationId,
                              ApplicationStatus toStatus,
                              ActorRole role,
                              String actorUser,
                              RejectionReason reason,
                              String note) {

        if (toStatus == null || role == null) {
            throw new IllegalArgumentException("toStatus and role are required");
        }
        if (!StringUtils.hasText(actorUser)) {
            // The DB enforces this too; failing here gives a clearer message.
            throw new IllegalArgumentException("actorUser is required — every status change records an actor");
        }

        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        if (toStatus == ApplicationStatus.PRELIMINARY_ACCEPTED || toStatus == ApplicationStatus.FINAL_ACCEPTED
                || toStatus == ApplicationStatus.ENROLLED) {
            // Match the preliminary builder's order: call capacity lock before application write.
            em.createNativeQuery("SELECT lock_call_admission_capacity(?1)")
                    .setFlushMode(jakarta.persistence.FlushModeType.COMMIT)
                    .setParameter(1, application.getCallStudyProgram().getId())
                    .getSingleResult();
        }

        // Hand the guard its inputs. Transaction-scoped, so they cannot leak to the next
        // user of this pooled connection.
        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_reason", reason == null ? "" : reason.name());
        setLocal("app.transition_note", note == null ? "" : note);

        application.setStatus(toStatus.name());
        try {
            // Flush inside the try: this is what actually issues the UPDATE and fires the
            // trigger, so the guard's rejection surfaces here and not at commit time.
            applications.saveAndFlush(application);
        } catch (DataAccessException | PersistenceException e) {
            throw new TransitionNotAllowedException(
                    "transition to %s by %s was rejected: %s"
                            .formatted(toStatus, role, rootMessage(e)), e);
        }
    }

    /**
     * {@code set_config(key, value, true)} — the parameterisable form of SET LOCAL.
     *
     * <p>FlushModeType.COMMIT is essential, not tidiness: Hibernate auto-flushes before a
     * native query by default, which would push any pending entity changes to the
     * database ahead of the status change. A caller that sets other columns first (the
     * candidate service sets the шифра/код and submission instant before submitting)
     * would then hit a half-updated row — e.g. a code assigned while the status is still
     * DRAFT, which V1's shape constraint rightly rejects. Suppressing the flush keeps the
     * whole submission in one UPDATE.
     */
    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(jakarta.persistence.FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null ? t.toString() : message.strip();
    }
}
