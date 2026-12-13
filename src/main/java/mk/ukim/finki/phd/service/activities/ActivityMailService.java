package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.time.Instant;
import java.util.List;

/**
 * What the координатор sees of the e-mails (A42.8f): how each was delivered, and which mentors
 * cannot be told anything. Read-only; sending is the dispatcher's.
 */
public interface ActivityMailService {

    /**
     * The mails about an event and about its submissions, the ones needing attention first:
     * FAILED, NO_ADDRESS, PENDING, SENT.
     *
     * @throws org.springframework.security.access.AccessDeniedException if the event is of a
     *         programme the actor does not act on
     */
    List<Delivery> deliveries(Long eventId, ActorRole role, String actorUser);

    /**
     * The mentors of current students who have no active account, in the actor's programmes.
     * {@code NotificationService} can tell them nothing, by mail or in the app (E3), and leaves no
     * row behind, so this is worked out from the students and not read from the outbox.
     */
    List<MentorWithoutAccount> mentorsWithoutAccount(ActorRole role, String actorUser);

    /**
     * One mail.
     *
     * @param address       where it was sent, or last tried; null before the first attempt
     * @param nextAttemptAt only for a PENDING mail
     */
    record Delivery(String recipient, String address, String template, String status, int attempts,
                    Instant sentAt, Instant nextAttemptAt) { }

    /**
     * @param deactivated true when there is an account but it is switched off
     * @param students    their current students in the actor's programmes, "name (programme code)"
     */
    record MentorWithoutAccount(String name, String email, boolean deactivated, List<String> students) { }
}
