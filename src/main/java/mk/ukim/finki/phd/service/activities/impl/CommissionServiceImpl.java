package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.Commission;
import mk.ukim.finki.phd.model.activities.CommissionMember;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.activities.CommissionMemberRepository;
import mk.ukim.finki.phd.repository.activities.CommissionRepository;
import mk.ukim.finki.phd.repository.activities.CommissionStatusChangeRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.service.activities.CommissionService;
import mk.ukim.finki.phd.service.activities.CommissionTransitionService;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class CommissionServiceImpl implements CommissionService {

    private final ActivitySubmissionRepository submissions;
    private final CommissionRepository commissions;
    private final CommissionMemberRepository members;
    private final CommissionStatusChangeRepository history;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;
    private final CommissionTransitionService transitions;

    public CommissionServiceImpl(ActivitySubmissionRepository submissions, CommissionRepository commissions,
                                 CommissionMemberRepository members, CommissionStatusChangeRepository history,
                                 AppUserRepository users, ProgrammeAccess programmeAccess,
                                 CommissionTransitionService transitions) {
        this.submissions = submissions;
        this.commissions = commissions;
        this.members = members;
        this.history = history;
        this.users = users;
        this.programmeAccess = programmeAccess;
        this.transitions = transitions;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OverviewRow> overview(ActorRole role, String actorUser) {
        AppUser acting = account(role, actorUser);
        List<ActivitySubmission> visible = submissions.findForCommissions().stream()
                .filter(s -> mayRead(s, role, acting)).toList();
        Map<Long, String> status = visible.isEmpty() ? Map.of()
                : commissions.findBySubmissionIds(visible.stream().map(ActivitySubmission::getId).toList()).stream()
                        .collect(Collectors.toMap(c -> c.getSubmission().getId(), Commission::getStatus));
        return visible.stream().map(s -> new OverviewRow(s.getId(), studentName(s), s.getTitle(),
                s.getEvent().getDefinition().getCode(), kind(s), s.getEvent().getAcademicYear(),
                s.getEvent().getDefinition().getStudyProgram().getCode(), s.getStatus(), status.get(s.getId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public View view(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        Commission c = commissions.findBySubmissionId(submissionId).orElse(null);
        AppUser mentor = mentorAccount(s);
        AppUser school = s.getEvent().getSchoolRepresentative();

        List<Member> memberRows = c == null ? List.of() : members.findForCommission(c.getId()).stream()
                .map(m -> new Member(m.getUser().getId(), m.getUser().getFullName(), m.getUser().getRole(),
                        mentor != null && mentor.getId().equals(m.getUser().getId()),
                        school != null && school.getId().equals(m.getUser().getId())))
                .toList();
        boolean compose = mayCompose(s, c, role);
        return new View(s.getId(), s.getEvent().getId(), studentName(s), s.getTitle(),
                s.getEvent().getDefinition().getCode(), kind(s), s.getEvent().getAcademicYear(), s.getStatus(),
                mentor == null ? null : mentor.getFullName(), school == null ? null : school.getFullName(),
                c == null ? null : c.getId(), c == null ? null : c.getStatus(),
                c == null || c.getProposedBy() == null ? null : c.getProposedBy().getFullName(),
                c == null ? null : c.getProposedRole(), c == null ? null : c.getProposedAt(),
                c == null || c.getApprovedBy() == null ? null : c.getApprovedBy().getFullName(),
                c == null ? null : c.getApprovedRole(), c == null ? null : c.getApprovedAt(),
                memberRows,
                c == null || "APPROVED".equals(c.getStatus()) ? List.of() : commissions.compositionIssues(c.getId()),
                c == null ? List.of() : history.findByCommissionIdOrderByChangedAtAscIdAsc(c.getId()),
                c == null ? List.of() : commissions.nextStatuses(c.getId(), role.name()),
                c == null && compose, compose && c != null,
                compose && c != null ? staffNotOn(memberRows) : List.of());
    }

    @Override
    @Transactional
    public void create(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if (commissions.findBySubmissionId(submissionId).isPresent()) {
            throw new IllegalStateException("commission.error.exists");
        }
        requireCompose(s, null, role);
        Commission c = new Commission();
        c.setSubmission(s);
        commissions.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void addMember(Long submissionId, Long appUserId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        Commission c = draft(submissionId);
        requireCompose(s, c, role);
        CommissionMember m = new CommissionMember();
        m.setCommission(c);
        m.setUser(users.findById(appUserId).orElseThrow(() -> new IllegalArgumentException("commission.error.noUser")));
        members.saveAndFlush(m);
    }

    @Override
    @Transactional
    public void removeMember(Long submissionId, Long appUserId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        Commission c = draft(submissionId);
        requireCompose(s, c, role);
        members.findByCommissionIdAndUserId(c.getId(), appUserId).ifPresent(m -> {
            members.delete(m);
            members.flush();
        });
    }

    @Override
    @Transactional
    public void step(Long submissionId, CommissionStatus toStatus, String note, ActorRole role, String actorUser) {
        readable(submissionId, role, actorUser);
        Commission c = commissions.findBySubmissionId(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("commission.error.none"));
        if (toStatus != CommissionStatus.DRAFT) {
            // The same codes the guard refuses on, so the screen can say which rule is unmet.
            List<String> issues = commissions.compositionIssues(c.getId());
            if (!issues.isEmpty()) {
                throw new IllegalStateException("commission.issue." + issues.get(0));
            }
        } else if (!StringUtils.hasText(note)) {
            throw new IllegalArgumentException("commission.error.reasonRequired");
        }
        transitions.transition(c.getId(), toStatus, role, actorUser, note == null ? null : note.strip());
    }

    // ---- access ----------------------------------------------------------------------

    private AppUser account(ActorRole role, String actorUser) {
        if (role == ActorRole.CANDIDATE) {
            throw new AccessDeniedException("a student does not see commissions here");
        }
        return users.findByUsernameIgnoreCase(actorUser).orElseThrow(() -> new AccessDeniedException("no account"));
    }

    /**
     * Acting as a mentor: the mentor's own students, and only for an account linked to a mentor
     * record (V11, {@code CurrentUser.isMentor}). The role-switching account (V10) holds the MENTOR
     * role but has no students, so it sees none; MENTOR is not programme-scoped, and the
     * programme rule below would otherwise give it every one. Anyone else: their programmes (V36).
     */
    private boolean mayRead(ActivitySubmission s, ActorRole role, AppUser acting) {
        if (role == ActorRole.MENTOR || acting.getMentor() != null) {
            return acting.getMentor() != null
                    && Objects.equals(acting.getMentor().getId(), s.getStudent().getApplication().getProposedMentorId());
        }
        return programmeAccess.scopeOf(role, acting.getUsername())
                .covers(s.getEvent().getDefinition().getStudyProgram().getId());
    }

    private ActivitySubmission readable(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = submissions.findForDisplay(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission"));
        if (!mayRead(s, role, account(role, actorUser))) {
            throw new AccessDeniedException("not this actor's submission");
        }
        return s;
    }

    /** Members are chosen while the commission is a draft of an accepted submission, by a role with an edge out of DRAFT. */
    private boolean mayCompose(ActivitySubmission s, Commission c, ActorRole role) {
        return "ACCEPTED".equals(s.getStatus())
                && (c == null || "DRAFT".equals(c.getStatus()))
                && commissions.composes(role.name(), kind(s));
    }

    private void requireCompose(ActivitySubmission s, Commission c, ActorRole role) {
        if (!mayCompose(s, c, role)) {
            throw new AccessDeniedException("this actor does not compose this commission now");
        }
    }

    private Commission draft(Long submissionId) {
        Commission c = commissions.findBySubmissionId(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("commission.error.none"));
        if (!"DRAFT".equals(c.getStatus())) {
            throw new IllegalStateException("commission.error.notDraft");
        }
        return c;
    }

    // ---- display -----------------------------------------------------------------------

    private AppUser mentorAccount(ActivitySubmission s) {
        Long mentorId = s.getStudent().getApplication().getProposedMentorId();
        return mentorId == null ? null : users.findByMentorId(mentorId).orElse(null);
    }

    private List<StaffOption> staffNotOn(List<Member> current) {
        var taken = current.stream().map(Member::userId).collect(Collectors.toSet());
        return users.findActiveStaff().stream().filter(u -> !taken.contains(u.getId()))
                .map(u -> new StaffOption(u.getId(), u.getFullName(), u.getRole())).toList();
    }

    private static String kind(ActivitySubmission s) {
        return s.getEvent().getDefinition().getKind();
    }

    private static String studentName(ActivitySubmission s) {
        Candidate c = s.getStudent().getApplication().getCandidate();
        return c.getFirstName() + " " + c.getLastName();
    }
}
