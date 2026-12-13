package mk.ukim.finki.phd.service.progress.impl;

import jakarta.persistence.EntityManager;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.progress.DoctoralAnnualReport;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.StudentConferenceParticipation;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.progress.DoctoralAnnualReportRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.progress.StudentConferenceParticipationRepository;
import mk.ukim.finki.phd.service.progress.AnnualReportService;
import mk.ukim.finki.phd.web.progress.AnnualReportForm;
import mk.ukim.finki.phd.web.progress.ConferenceForm;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.security.access.AccessDeniedException;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
public class AnnualReportServiceImpl implements AnnualReportService {

    private static final Set<String> EDITABLE = Set.of("DRAFT", "SUPERVISOR_REVISION", "COORDINATOR_REVISION");

    /** Approved by the mentor; the final decision is next. */
    private static final String AWAITING_DECISION = "SUPERVISOR_APPROVED";

    private final AppUserRepository users;
    private final DoctoralStudentRepository students;
    private final DoctoralAnnualReportRepository reports;
    private final StudentConferenceParticipationRepository conferences;
    private final EntityManager entityManager;
    private final ProgrammeAccess programmeAccess;

    public AnnualReportServiceImpl(AppUserRepository users, DoctoralStudentRepository students,
                                   DoctoralAnnualReportRepository reports,
                                   StudentConferenceParticipationRepository conferences,
                                   EntityManager entityManager, ProgrammeAccess programmeAccess) {
        this.programmeAccess = programmeAccess;
        this.users = users;
        this.students = students;
        this.reports = reports;
        this.conferences = conferences;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctoralStudent> studentsForCandidate(String username) {
        AppUser user = requireCandidate(username);
        return students.findForCandidate(user.getCandidate().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctoralAnnualReport> reportsForCandidate(String username) {
        AppUser user = requireCandidate(username);
        return reports.findForCandidate(user.getCandidate().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public DoctoralAnnualReport reportForCandidate(Long reportId, String username) {
        AppUser user = requireCandidate(username);
        DoctoralAnnualReport report = displayReport(reportId);
        requireCandidateOwns(report, user);
        return report;
    }

    @Override
    @Transactional
    public DoctoralAnnualReport saveDraft(Long reportId, AnnualReportForm form, String username) {
        AppUser user = requireCandidate(username);
        DoctoralAnnualReport report;
        if (reportId == null) {
            validateAcademicYear(form.getAcademicYear());
            DoctoralStudent student = students.findForCandidate(user.getCandidate().getId()).stream()
                    .filter(s -> s.getId().equals(form.getStudentId()))
                    .findFirst().orElseThrow(() -> new AccessDeniedException("not an enrolled student"));
            // One report per student and year (V26): a repeated create edits that one.
            report = reports.findByStudentIdAndAcademicYear(student.getId(), form.getAcademicYear())
                    .orElseGet(() -> {
                        DoctoralAnnualReport created = new DoctoralAnnualReport();
                        created.setStudent(student);
                        created.setAcademicYear(form.getAcademicYear());
                        return created;
                    });
        } else {
            report = reportForCandidate(reportId, username);
        }
        requireEditable(report);

        report.setResearchProgress(clean(form.getResearchProgress()));
        report.setCompletedWork(clean(form.getCompletedWork()));
        report.setChallenges(clean(form.getChallenges()));
        report.setNextYearPlan(clean(form.getNextYearPlan()));
        DoctoralAnnualReport saved = reports.saveAndFlush(report);
        return displayReport(saved.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentConferenceParticipation> conferencesForCandidate(Long reportId, String username) {
        reportForCandidate(reportId, username);
        return conferences.findByAnnualReportIdOrderByEventStartAsc(reportId);
    }

    @Override
    @Transactional
    public void addConference(Long reportId, ConferenceForm form, String username) {
        DoctoralAnnualReport report = reportForCandidate(reportId, username);
        requireEditable(report);
        String eventName = required(form.getEventName(), "annual.error.conferenceRequired", 255);
        String role = required(form.getParticipationRole(), "annual.error.conferenceRole", 32);
        if (!Set.of("PRESENTER", "CO_AUTHOR", "ATTENDEE").contains(role)) {
            throw new IllegalArgumentException("annual.error.conferenceRole");
        }
        LocalDate start = form.getEventStart();
        LocalDate end = form.getEventEnd();
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("annual.error.conferenceDates");
        }

        StudentConferenceParticipation item = new StudentConferenceParticipation();
        item.setAnnualReport(report);
        item.setEventName(eventName);
        item.setOrganizer(optional(form.getOrganizer(), 255));
        item.setVenue(optional(form.getVenue(), 255));
        item.setEventStart(start);
        item.setEventEnd(end);
        item.setParticipationRole(role);
        item.setContributionTitle(optional(form.getContributionTitle(), 500));
        item.setEvidenceReference(optional(form.getEvidenceReference(), 1000));
        conferences.save(item);
    }

    @Override
    @Transactional
    public void removeConference(Long reportId, Long conferenceId, String username) {
        DoctoralAnnualReport report = reportForCandidate(reportId, username);
        requireEditable(report);
        StudentConferenceParticipation item = conferences.findByIdAndAnnualReportId(conferenceId, reportId)
                .orElseThrow(() -> new AccessDeniedException("conference does not belong to this report"));
        conferences.delete(item);
    }

    @Override
    @Transactional
    public void submit(Long reportId, String username) {
        DoctoralAnnualReport report = reportForCandidate(reportId, username);
        requireEditable(report);
        if (blank(report.getResearchProgress()) || blank(report.getCompletedWork())
                || blank(report.getNextYearPlan())) {
            throw new IllegalArgumentException("annual.error.requiredSections");
        }
        stampActor(ActorRole.CANDIDATE, username, "Student submitted annual progress report");
        report.setSubmittedAt(Instant.now());
        report.setStatus("SUBMITTED");
        reports.saveAndFlush(report);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctoralAnnualReport> reportsForMentor(String username) {
        return reports.findForMentor(requireMentor(username).getMentor().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public DoctoralAnnualReport reportForMentor(Long reportId, String username) {
        AppUser mentor = requireMentor(username);
        DoctoralAnnualReport report = displayReport(reportId);
        if (!mentor.getMentor().getId().equals(report.getStudent().getApplication().getProposedMentorId())) {
            throw new AccessDeniedException("this student is not assigned to this mentor");
        }
        return report;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentConferenceParticipation> conferencesForMentor(Long reportId, String username) {
        reportForMentor(reportId, username);
        return conferences.findByAnnualReportIdOrderByEventStartAsc(reportId);
    }

    @Override
    @Transactional
    public void reviewByMentor(Long reportId, ActorRole role, String username, boolean approve, String feedback) {
        DoctoralAnnualReport report = reportForMentor(reportId, username);
        if (!"SUBMITTED".equals(report.getStatus())) {
            throw new IllegalStateException("annual.error.mentorAlreadyReviewed");
        }
        String note = feedback == null ? "" : feedback.trim();
        if (!approve && note.isBlank()) {
            throw new IllegalArgumentException("annual.error.feedbackRequired");
        }
        stampActor(role, username, note);
        report.setMentorFeedback(emptyToNull(note));
        report.setMentorReviewedBy(username);
        report.setMentorReviewedAt(Instant.now());
        report.setStatus(approve ? "SUPERVISOR_APPROVED" : "SUPERVISOR_REVISION");
        reports.saveAndFlush(report);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctoralAnnualReport> reportsForProgramme(String academicYear, ActorRole actingRole, String username) {
        ProgrammeScope scope = programmeAccess.scopeOf(actingRole, username);
        List<DoctoralAnnualReport> all = reports.findAllForDisplay().stream()
                .filter(r -> scope.covers(
                        r.getStudent().getApplication().getCallStudyProgram().getStudyProgram().getId()))
                .toList();
        return blank(academicYear) ? all : all.stream()
                .filter(report -> academicYear.equals(report.getAcademicYear())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DoctoralAnnualReport reportForProgramme(Long reportId, ActorRole actingRole, String username) {
        DoctoralAnnualReport report = displayReport(reportId);
        programmeAccess.require(actingRole, username, report.getStudent().getApplication());
        return report;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentConferenceParticipation> conferencesForProgramme(Long reportId, ActorRole actingRole,
                                                                        String username) {
        reportForProgramme(reportId, actingRole, username);
        return conferences.findByAnnualReportIdOrderByEventStartAsc(reportId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayDecide(Long reportId, ActorRole actingRole, String username) {
        DoctoralAnnualReport report = reportForProgramme(reportId, actingRole, username);
        return AWAITING_DECISION.equals(report.getStatus())
                && !reports.nextStatuses(reportId, actingRole.name()).isEmpty();
    }

    @Override
    @Transactional
    public void decide(Long reportId, ActorRole actingRole, String username, boolean approve, String feedback) {
        // The programme (V36; V37's trigger is the authority for it).
        DoctoralAnnualReport report = reportForProgramme(reportId, actingRole, username);
        if (!AWAITING_DECISION.equals(report.getStatus())) {
            throw new IllegalStateException("annual.error.coordinatorAlreadyReviewed");
        }
        String note = feedback == null ? "" : feedback.trim();
        if (!approve && note.isBlank()) {
            throw new IllegalArgumentException("annual.error.feedbackRequired");
        }
        String decision = approve ? "APPROVED" : "COORDINATOR_REVISION";
        // Whose decision it is, is a row (V74, open question #14). The guard asks again.
        if (!reports.nextStatuses(reportId, actingRole.name()).contains(decision)) {
            throw new AccessDeniedException("annual.error.notYourDecision");
        }
        stampActor(actingRole, username, note);
        report.setCoordinatorFeedback(emptyToNull(note));
        report.setCoordinatorReviewedBy(username);
        report.setCoordinatorReviewedAt(Instant.now());
        report.setStatus(decision);
        reports.saveAndFlush(report);
    }

    private AppUser requireCandidate(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getCandidate() == null) {
            throw new AccessDeniedException("this account is not linked to a candidate");
        }
        return user;
    }

    private AppUser requireMentor(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getMentor() == null) {
            throw new AccessDeniedException("this account is not linked to a mentor");
        }
        return user;
    }

    private DoctoralAnnualReport displayReport(Long id) {
        return reports.findForDisplay(id)
                .orElseThrow(() -> new IllegalArgumentException("annual.error.notFound"));
    }

    private static void requireCandidateOwns(DoctoralAnnualReport report, AppUser user) {
        if (!report.getStudent().getApplication().getCandidate().getId().equals(user.getCandidate().getId())) {
            throw new AccessDeniedException("this report belongs to another candidate");
        }
    }

    private void requireEditable(DoctoralAnnualReport report) {
        if (!EDITABLE.contains(report.getStatus())) {
            throw new IllegalStateException("annual.error.notEditable");
        }
    }

    private void stampActor(ActorRole role, String username, String note) {
        entityManager.createNativeQuery("select set_config('app.actor_role', :value, true)")
                .setParameter("value", role.name()).getSingleResult();
        entityManager.createNativeQuery("select set_config('app.actor_user', :value, true)")
                .setParameter("value", username).getSingleResult();
        entityManager.createNativeQuery("select set_config('app.transition_note', :value, true)")
                .setParameter("value", note == null ? "" : note).getSingleResult();
    }

    private static void validateAcademicYear(String value) {
        if (value == null || !value.matches("^[0-9]{4}/[0-9]{4}$")) {
            throw new IllegalArgumentException("annual.error.yearFormat");
        }
        int start = Integer.parseInt(value.substring(0, 4));
        int end = Integer.parseInt(value.substring(5));
        if (end != start + 1) {
            throw new IllegalArgumentException("annual.error.yearFormat");
        }
    }

    private static String required(String value, String errorKey, int max) {
        String cleaned = value == null ? "" : value.trim();
        if (cleaned.isBlank() || cleaned.length() > max) {
            throw new IllegalArgumentException(errorKey);
        }
        return cleaned;
    }

    private static String optional(String value, int max) {
        String cleaned = clean(value);
        if (cleaned.length() > max) {
            throw new IllegalArgumentException("annual.error.fieldTooLong");
        }
        return emptyToNull(cleaned);
    }

    private static String clean(String value) { return value == null ? "" : value.trim(); }
    private static String emptyToNull(String value) { return value == null || value.isBlank() ? null : value; }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
