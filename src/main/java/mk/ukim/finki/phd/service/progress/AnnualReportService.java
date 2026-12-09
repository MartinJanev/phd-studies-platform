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
    void reviewByMentor(Long reportId, String username, boolean approve, String feedback);

    /**
     * The coordinator's side. A координатор is bound to the programmes assigned to the account
     * (V36): the list holds only their students' reports, and a single report of another
     * programme is refused with {@code AccessDeniedException} — reading it included.
     */
    List<DoctoralAnnualReport> reportsForCoordinator(String academicYear, ActorRole actingRole, String username);
    DoctoralAnnualReport reportForCoordinator(Long reportId, ActorRole actingRole, String username);
    List<StudentConferenceParticipation> conferencesForCoordinator(Long reportId, ActorRole actingRole,
                                                                   String username);
    void reviewByCoordinator(Long reportId, String username, ActorRole actingRole,
                             boolean approve, String feedback);
}
