package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ConferenceOutcome;
import mk.ukim.finki.phd.model.activities.ConferenceOutcomeChange;
import mk.ukim.finki.phd.model.activities.ConferenceOutcomeSignature;
import mk.ukim.finki.phd.model.activities.CommissionMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** A42.5: the conference outcome (V78), its signatures, its history, and the questions the guard asks. */
public interface ConferenceOutcomeRepository extends JpaRepository<ConferenceOutcome, Long> {

    @Query("""
            select o from ConferenceOutcome o join fetch o.recordedBy
            where o.submission.id = :submissionId
            """)
    Optional<ConferenceOutcome> findBySubmissionId(@Param("submissionId") Long submissionId);

    @Query("""
            select g from ConferenceOutcomeSignature g join fetch g.user
            where g.outcome.id = :outcomeId order by g.signedAt, g.id
            """)
    List<ConferenceOutcomeSignature> signatures(@Param("outcomeId") Long outcomeId);

    @Query("""
            select h from ConferenceOutcomeChange h left join fetch h.signer
            where h.conferenceOutcome.id = :outcomeId order by h.changedAt, h.id
            """)
    List<ConferenceOutcomeChange> history(@Param("outcomeId") Long outcomeId);

    /** The members of the submission's APPROVED commission; empty if it has none yet. */
    @Query("""
            select m from CommissionMember m join fetch m.user
            where m.commission.submission.id = :submissionId and m.commission.status = 'APPROVED'
            order by m.id
            """)
    List<CommissionMember> approvedMembers(@Param("submissionId") Long submissionId);

    /** The conference events where this account sits on an approved commission. */
    @Query(value = """
            SELECT DISTINCT s.event_id FROM commission c
              JOIN commission_member m ON m.commission_id = c.id
              JOIN activity_submission s ON s.id = c.submission_id
             WHERE m.app_user_id = :userId AND c.status = 'APPROVED'
            """, nativeQuery = true)
    List<Long> eventsWhereMember(@Param("userId") Long userId);

    /**
     * V78's own answer to "may this actor {@code action} (RECORD, or SIGN) {@code outcome} on the
     * submission now?": NULL if so, else a code (NOT_CONFERENCE, NOT_ON_AGENDA, SESSION_CLOSED,
     * NOT_MEMBER, ROLE). The guard raises on the same function, so the screen and the database
     * cannot disagree.
     */
    @Query(value = "SELECT conference_outcome_refusal(:submissionId, :outcome, :role, :username, :action)", nativeQuery = true)
    String refusal(@Param("submissionId") Long submissionId, @Param("outcome") String outcome,
                   @Param("role") String role, @Param("username") String username, @Param("action") String action);

    /** The seat (MENTOR, SCHOOL, HEAD or null) the member holds now, as V78 records it on a signature. */
    @Query(value = "SELECT conference_member_seat(:submissionId, :userId)", nativeQuery = true)
    String seat(@Param("submissionId") Long submissionId, @Param("userId") Long userId);
}
