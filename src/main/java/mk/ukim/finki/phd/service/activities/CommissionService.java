package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.CommissionStatusChange;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;

import java.time.Instant;
import java.util.List;

/**
 * A42.3e: the commission of an accepted Art. 42 submission. Who composes, proposes and approves
 * is not decided here: it is {@code commission_allowed_transition} (V77, open question #9), and
 * the screens offer exactly what those rows allow. A mentor's account acts only for the
 * mentor's own students; an organiser's only on its programmes (V36).
 */
public interface CommissionService {

    /** The accepted submissions this actor may see, with the state of their commission. */
    List<OverviewRow> overview(ActorRole role, String actorUser);

    View view(Long submissionId, ActorRole role, String actorUser);

    /** An empty draft commission for an accepted submission. */
    void create(Long submissionId, ActorRole role, String actorUser);

    void addMember(Long submissionId, Long appUserId, ActorRole role, String actorUser);

    void removeMember(Long submissionId, Long appUserId, ActorRole role, String actorUser);

    /** Propose, approve (or assemble), or return a proposal with a reason. */
    void step(Long submissionId, CommissionStatus toStatus, String note, ActorRole role, String actorUser);

    record OverviewRow(Long submissionId, String studentName, String title, String activityCode, String kind,
                       String academicYear, String programme, String submissionStatus, String commissionStatus) {}

    record View(Long submissionId, Long eventId, String studentName, String title, String activityCode,
                String kind, String academicYear, String submissionStatus,
                String mentorName, String schoolRepresentativeName,
                Long commissionId, String commissionStatus,
                String proposedBy, String proposedRole, Instant proposedAt,
                String approvedBy, String approvedRole, Instant approvedAt,
                List<Member> members, List<String> issues, List<CommissionStatusChange> history,
                List<String> nextStatuses, boolean mayCreate, boolean mayCompose, List<StaffOption> staff) {

        public boolean seminar() {
            return "SEMINAR".equals(kind);
        }

        /** The reason of the latest return, which is what the proposer has to address. */
        public String returnReason() {
            for (int i = history.size() - 1; i >= 0; i--) {
                if ("DRAFT".equals(history.get(i).getToStatus())) return history.get(i).getNote();
            }
            return null;
        }
    }

    record Member(Long userId, String fullName, String role, boolean studentsMentor, boolean schoolRepresentative) {}

    record StaffOption(Long id, String fullName, String role) {}
}
