package mk.ukim.finki.phd.service.activities.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import mk.ukim.finki.phd.model.activities.Commission;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.activities.CommissionRepository;
import mk.ukim.finki.phd.service.activities.CommissionTransitionService;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Same shape as {@code ActivitySubmissionTransitionServiceImpl}; see {@code ApplicationTransitionServiceImpl} for why. */
@Service
public class CommissionTransitionServiceImpl implements CommissionTransitionService {

    private final CommissionRepository commissions;

    @PersistenceContext
    private EntityManager em;

    public CommissionTransitionServiceImpl(CommissionRepository commissions) {
        this.commissions = commissions;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void transition(Long commissionId, CommissionStatus toStatus, ActorRole role, String actorUser, String note) {
        if (toStatus == null || role == null || !StringUtils.hasText(actorUser)) {
            throw new IllegalArgumentException("toStatus, role and actorUser are required");
        }
        Commission commission = commissions.findById(commissionId)
                .orElseThrow(() -> new IllegalArgumentException("no commission " + commissionId));

        setLocal("app.actor_role", role.name());
        setLocal("app.actor_user", actorUser);
        setLocal("app.transition_note", note == null ? "" : note);

        commission.setStatus(toStatus.name());
        try {
            commissions.saveAndFlush(commission);
        } catch (DataAccessException | PersistenceException e) {
            throw new TransitionNotAllowedException(
                    "commission %d to %s by %s was rejected".formatted(commissionId, toStatus, role), e);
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
