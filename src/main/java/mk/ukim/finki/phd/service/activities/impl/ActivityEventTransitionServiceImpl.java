package mk.ukim.finki.phd.service.activities.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.service.activities.ActivityEventTransitionService;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Same shape as {@code ApplicationTransitionServiceImpl}, for the same reasons: the actor
 * settings go through the EntityManager so they share the UPDATE's connection, are
 * transaction-scoped (REQUIRED), and are set with flush mode COMMIT so that pending edits
 * (a deadline, a date) land in the same UPDATE as the status.
 */
@Service
public class ActivityEventTransitionServiceImpl implements ActivityEventTransitionService {

    private final ActivityEventRepository events;

    @PersistenceContext
    private EntityManager em;

    public ActivityEventTransitionServiceImpl(ActivityEventRepository events) {
        this.events = events;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void transition(Long eventId, ActivityEventStatus toStatus, ActorRole role, String actorUser, String note) {
        if (toStatus == null || role == null || !StringUtils.hasText(actorUser)) {
            throw new IllegalArgumentException("toStatus, role and actorUser are required");
        }
        ActivityEvent event = events.findById(eventId)
                .orElseThrow(() -> new IllegalArgumentException("no activity event " + eventId));

        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", note == null ? "" : note);

        event.setStatus(toStatus.name());
        try {
            events.saveAndFlush(event);
        } catch (DataAccessException | PersistenceException e) {
            throw new TransitionNotAllowedException(
                    "event %d to %s by %s was rejected".formatted(eventId, toStatus, role), e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void extendDeadline(Long eventId, java.time.Instant newDeadline, ActorRole role, String actorUser, String note) {
        if (newDeadline == null || role == null || !StringUtils.hasText(actorUser)) {
            throw new IllegalArgumentException("newDeadline, role and actorUser are required");
        }
        ActivityEvent event = events.findById(eventId)
                .orElseThrow(() -> new IllegalArgumentException("no activity event " + eventId));

        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", note == null ? "" : note);

        event.setSubmissionDeadline(newDeadline);
        events.saveAndFlush(event);
    }

    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }
}
