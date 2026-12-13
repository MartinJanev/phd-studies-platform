package mk.ukim.finki.phd.service.activities.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionTransitionService;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Same shape as {@code ActivityEventTransitionServiceImpl}; see {@code ApplicationTransitionServiceImpl} for why. */
@Service
public class ActivitySubmissionTransitionServiceImpl implements ActivitySubmissionTransitionService {

    private final ActivitySubmissionRepository submissions;

    @PersistenceContext
    private EntityManager em;

    public ActivitySubmissionTransitionServiceImpl(ActivitySubmissionRepository submissions) {
        this.submissions = submissions;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void transition(Long submissionId, ActivitySubmissionStatus toStatus, ActorRole role, String actorUser, String note) {
        if (toStatus == null || role == null || !StringUtils.hasText(actorUser)) {
            throw new IllegalArgumentException("toStatus, role and actorUser are required");
        }
        ActivitySubmission submission = submissions.findById(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("no activity submission " + submissionId));

        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", note == null ? "" : note);

        submission.setStatus(toStatus.name());
        try {
            submissions.saveAndFlush(submission);
        } catch (DataAccessException | PersistenceException e) {
            throw new TransitionNotAllowedException(
                    "submission %d to %s by %s was rejected".formatted(submissionId, toStatus, role), e);
        }
    }

    private void setLocal(String key, String value) {
        em.createNativeQuery("SELECT set_config(?1, ?2, true)")
                .setFlushMode(FlushModeType.COMMIT)
                .setParameter(1, key)
                .setParameter(2, value)
                .getSingleResult();
    }
}
