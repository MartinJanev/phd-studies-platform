package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.PriorEducation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The candidate's own application flow (Art. 25). */
public interface CandidateApplicationService {

    List<Application> myApplications(String username);

    /** Load one, ensuring it belongs to this candidate. */
    Application myApplication(Long applicationId, String username);

    /** Start a DRAFT application for a programme within a конкурс. */
    Application createDraft(String username, Long callStudyProgramId, String researchInterest);

    List<PriorEducation> priorEducation(Long applicationId, String username);

    void addPriorEducation(Long applicationId, String username, String kind, String institution,
                           String programName, BigDecimal ects, BigDecimal gpa,
                           boolean taughtInEnglish, LocalDate completedOn);

    /**
     * Submit the application: assigns the шифра/код and submission instant, then moves
     * DRAFT → SUBMITTED through the guarded transition service. The database enforces the
     * window, the document checklist and code immutability.
     */
    void submit(Long applicationId, String username);
}
