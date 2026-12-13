package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.model.progress.DoctoralAnnualReport;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.StudentConferenceParticipation;
import mk.ukim.finki.phd.web.progress.AnnualReportForm;
import mk.ukim.finki.phd.web.progress.ConferenceForm;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.util.List;

public interface AnnualReportService {
    List<DoctoralStudent> studentsForCandidate(String username);
    List<DoctoralAnnualReport> reportsForCandidate(String username);
    DoctoralAnnualReport reportForCandidate(Long reportId, String username);
    DoctoralAnnualReport saveDraft(Long reportId, AnnualReportForm form, String username);
    List<StudentConferenceParticipation> conferencesForCandidate(Long reportId, String username);
    void addConference(Long reportId, ConferenceForm form, String username);
    void removeConference(Long reportId, Long conferenceId, String username);
    void submit(Long reportId, String username);

    List<DoctoralAnnualReport> reportsForMentor(String username);
    DoctoralAnnualReport reportForMentor(Long reportId, String username);
    List<StudentConferenceParticipation> conferencesForMentor(Long reportId, String username);
    /** Approve, or return with a reason. {@code role} is the acting role; the database checks it. */
    void reviewByMentor(Long reportId, ActorRole role, String username, boolean approve, String feedback);

    /**
     * The programme's side: the совет, which makes the final decision, and the координатор, who
     * follows the reports (V74, open question #14). A role bound to programmes (V36) sees its own
     * students' reports only; a report of another programme is refused with
     * {@code AccessDeniedException}, reading included. Who may open these screens at all is
     * {@code SecurityConfig}'s; who decides is {@code annual_report_allowed_transition}'s.
     */
    List<DoctoralAnnualReport> reportsForProgramme(String academicYear, ActorRole actingRole, String username);
    DoctoralAnnualReport reportForProgramme(Long reportId, ActorRole actingRole, String username);
    List<StudentConferenceParticipation> conferencesForProgramme(Long reportId, ActorRole actingRole,
                                                                 String username);

    /** Whether this role makes the final decision on the report as it stands now. */
    boolean mayDecide(Long reportId, ActorRole actingRole, String username);

    /** The final decision, after the mentor's approval: approve, or return to the student with a reason. */
    void decide(Long reportId, ActorRole actingRole, String username, boolean approve, String feedback);
}
