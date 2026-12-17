package mk.ukim.finki.phd.config;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.common.Professor;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import mk.ukim.finki.phd.repository.common.MentorRepository;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Demo data for local development — {@code dev} profile only, never production.
 *
 * <p>Without this a fresh clone has no users, and since every screen is behind a login
 * nobody could get in. Run with {@code --spring.profiles.active=dev} and sign in with any
 * of the accounts below (all password {@code lozinka}).
 *
 * <p>Real конкурс data (actual slot counts, which programme grants the Art. 21 exception)
 * comes from the published Конкурс — the numbers here are placeholders for demoing.
 */
@Component
@Profile("dev")
public class DevDataSeeder implements CommandLineRunner {

    private static final String DEMO_PASSWORD = "lozinka";

    private final StudentStatusService studentStatuses;
    private final StudyProgramRepository studyPrograms;
    private final CallRepository calls;
    private final CallStudyProgramRepository callStudyPrograms;
    private final CandidateRepository candidates;
    private final AppUserRepository users;
    private final MentorRepository mentors;
    private final mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository accreditedMentors;
    private final mk.ukim.finki.phd.repository.common.CallStudyProgramRequiredDocumentRepository requiredDocuments;
    private final mk.ukim.finki.phd.repository.common.ProfessorRepository professors;
    private final ApplicationRepository applications;
    private final mk.ukim.finki.phd.repository.common.AppUserStudyProgramRepository programmeAssignments;
    private final PasswordEncoder encoder;
    private final mk.ukim.finki.phd.repository.admission.MentorConsentRepository consents;
    private final mk.ukim.finki.phd.service.enrollment.EnrollmentService enrollment;
    private final mk.ukim.finki.phd.repository.activities.ActivityDefinitionRepository activityDefinitions;
    private final mk.ukim.finki.phd.repository.activities.ActivityEventRepository activityEvents;
    private final mk.ukim.finki.phd.service.activities.ActivityEventTransitionService eventTransitions;
    private final mk.ukim.finki.phd.service.activities.ActivitySubmissionService activitySubmissions;

    public DevDataSeeder(StudyProgramRepository studyPrograms, CallRepository calls,
                         CallStudyProgramRepository callStudyPrograms, CandidateRepository candidates,
                         AppUserRepository users, MentorRepository mentors, PasswordEncoder encoder,
                         mk.ukim.finki.phd.repository.common.CallStudyProgramRequiredDocumentRepository requiredDocuments,
                         mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository accreditedMentors,
                         mk.ukim.finki.phd.repository.common.ProfessorRepository professors,
                         ApplicationRepository applications,
                         mk.ukim.finki.phd.repository.common.AppUserStudyProgramRepository programmeAssignments,
                         mk.ukim.finki.phd.repository.admission.MentorConsentRepository consents,
                         mk.ukim.finki.phd.service.enrollment.EnrollmentService enrollment,
                         mk.ukim.finki.phd.repository.activities.ActivityDefinitionRepository activityDefinitions,
                         mk.ukim.finki.phd.repository.activities.ActivityEventRepository activityEvents,
                         mk.ukim.finki.phd.service.activities.ActivityEventTransitionService eventTransitions,
                         mk.ukim.finki.phd.service.activities.ActivitySubmissionService activitySubmissions,
                         StudentStatusService studentStatuses) {
        this.studentStatuses = studentStatuses;
        this.activitySubmissions = activitySubmissions;
        this.consents = consents;
        this.enrollment = enrollment;
        this.activityDefinitions = activityDefinitions;
        this.activityEvents = activityEvents;
        this.eventTransitions = eventTransitions;
        this.programmeAssignments = programmeAssignments;
        this.professors = professors;
        this.applications = applications;
        this.studyPrograms = studyPrograms;
        this.calls = calls;
        this.callStudyPrograms = callStudyPrograms;
        this.candidates = candidates;
        this.users = users;
        this.mentors = mentors;
        this.requiredDocuments = requiredDocuments;
        this.accreditedMentors = accreditedMentors;
        this.encoder = encoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (users.count() > 0) {
            return; // already seeded
        }

        StudyProgram inf = studyProgram("INF", "Информатика", "Informatics");
        StudyProgram kni = studyProgram("KNI", "Компјутерски науки и инженерство",
                "Computer Science and Engineering");

        // Seeded the way a coordinator builds one: DRAFT first, then programmes, documents
        // and accredited mentors, and only then published. V15 refuses publication of a
        // конкурс whose programmes have no mentors (Art. 20(3)), so the order is the rule.
        Call call = new Call();
        Timeline dates = timeline(LocalDate.now());
        call.setAcademicYear(dates.academicYear());
        call.setName("Конкурс за запишување на трет циклус студии " + dates.academicYear());
        call.setNameEn("Call for third-cycle studies " + dates.academicYear());
        call.setStatus("DRAFT");
        call.setOrganizerUnit("Факултет за информатички науки и компјутерско инженерство, УКИМ");
        call.setSelectionCriteria("""
                Просечен успех од претходно завршеното образование (60%), \
                релевантност на истражувачкиот интерес за студиската програма (25%), \
                и претходно истражувачко искуство (15%).""");
        // Art. 20(1): published in English as well — V50/V52 refuse publication without it.
        call.setOrganizerUnitEn("Faculty of Computer Science and Engineering, Ss. Cyril and Methodius University in Skopje");
        call.setSelectionCriteriaEn("""
                Grade point average in prior studies (60%), \
                relevance of the research interest to the study programme (25%), \
                and prior research experience (15%).""");
        call.setTeachingStartsOn(dates.teachingStartsOn());
        call.setSubmissionDeadline(dates.submissionDeadline());
        call.setPreliminaryListDate(dates.preliminaryListDate());
        call.setAppealDeadline(dates.appealDeadline());
        call.setAppealDecisionDeadline(dates.appealDecisionDeadline());
        call.setFinalListDate(dates.finalListDate());
        call.setEnrollmentDeadline(dates.enrollmentDeadline());
        call = calls.save(call);

        // INF grants the Art. 21 exception; KNI does not — so both paths are demoable.
        CallStudyProgram infCsp = callStudyProgram(call, inf, 10, new BigDecimal("7.50"));
        CallStudyProgram kniCsp = callStudyProgram(call, kni, 15, null);

        // The specification's minimal required-document list (Art. 25). Only a couple are
        // mandatory in the demo, so submitting is quick but the checklist is real.
        requiredDocuments(infCsp);
        requiredDocuments(kniCsp);

        Candidate ana = new Candidate();
        ana.setFirstName("Ана");
        ana.setLastName("Стојанова");
        ana.setEmail("ana@example.mk");
        ana.setDateOfBirth(LocalDate.of(1998, 4, 12));
        ana.setCitizenship("MK");
        ana.setIdentityDocumentType("NATIONAL_ID");
        ana.setIdentityDocumentNumber("1204998455012");
        ana = candidates.save(ana);

        user("ana", "Ана Стојанова", "ana@example.mk", "CANDIDATE", ana);
        user("sluzba", "Студентска служба", "sluzba@finki.ukim.mk", "ADMIN_OFFICE", null);
        AppUser koordinator =
                user("koordinator", "Координатор", "koordinator@finki.ukim.mk", "COORDINATOR", null);
        // A координатор acts only on the programmes assigned to them (V36) — with none, on
        // nothing. The demo has one coordinator account, so it gets both programmes;
        // /admin/coordinators takes one away again to see the scoping at work.
        programmeAssignments.save(new mk.ukim.finki.phd.model.common.AppUserStudyProgram(koordinator, inf, "seed"));
        programmeAssignments.save(new mk.ukim.finki.phd.model.common.AppUserStudyProgram(koordinator, kni, "seed"));
        user("sovet", "Совет на студиската програма", "sovet@finki.ukim.mk", "SP_COUNCIL", null);
        user("strucen", "Стручен совет", "strucen@ukim.mk", "DOCTORAL_BOARD", null);
        // Art. 32(2): the декан signs the договор; the служба no longer stands in (RC.2).
        user("dekan", "Декан", "dekan@finki.ukim.mk", "DEAN", null);

        // A mentor, with an account so they can grant their own consent (Art. 31).
        //
        // She is number 44 in the elaborate's Табела 7.1, so V23 already seeded her as a
        // professor — reuse that row rather than creating the same human twice. The
        // elaborate records no email, so give her one here: she needs to log in, and the
        // catalogue seed cannot supply what the source document does not contain.
        Professor biljanaProfessor = professors
                .findByFirstNameAndLastName("Билјана", "Тојтовска Рибарски")
                .orElseThrow(() -> new IllegalStateException(
                        "V23 should have seeded Билјана Тојтовска Рибарски as a professor"));
        if (biljanaProfessor.getEmail() == null) {
            biljanaProfessor.setEmail("biljana.tojtovska@finki.ukim.mk");
            biljanaProfessor = professors.save(biljanaProfessor);
        }

        // V57 seeded her as an accredited mentor too (Табела 8.1, number 42).
        Mentor biljana = mentors.findByProfessor(biljanaProfessor)
                .orElseThrow(() -> new IllegalStateException(
                        "V57 should have seeded Билјана Тојтовска Рибарски as a mentor"));
        mentorUser("mentor", biljana);

        // Accredit her for both programmes so a candidate has someone to propose
        // (Art. 20(3): the конкурс is tied to a list of accredited mentors with places).
        accredit(infCsp, biljana, 3);
        accredit(kniCsp, biljana, 3);
        // Art. 8 (V47): the Стручен совет confirms each list before the конкурс is published.
        callStudyPrograms.confirmMentorList(infCsp.getId(), Instant.now(), "strucen");
        callStudyPrograms.confirmMentorList(kniCsp.getId(), Instant.now(), "strucen");

        // Now the конкурс can go out (V15). The publication date is set explicitly rather
        // than via CallService.advance(): Art. 20(4) wants five months' notice, and a demo
        // конкурс whose teaching starts this October could not be published today.
        call.setStatus("PUBLISHED");
        call.setPublishedOn(dates.publishedOn());
        // saveAndFlush, not save: Hibernate's action queue runs entity INSERTs before
        // UPDATEs within a flush, so Ана's application below would otherwise reach the
        // database while this конкурс was still DRAFT — and V1's trigger refuses a
        // submission to a DRAFT конкурс (Art. 20).
        calls.saveAndFlush(call);

        // The demo account: may switch to any role, and reach the administration screen.
        // It has its own candidate record so it can also act as a candidate and apply.
        Candidate adminAsCandidate = new Candidate();
        adminAsCandidate.setFirstName("Демо");
        adminAsCandidate.setLastName("Администратор");
        adminAsCandidate.setEmail("admin@finki.ukim.mk");
        adminAsCandidate.setDateOfBirth(LocalDate.of(1990, 1, 1));
        adminAsCandidate.setCitizenship("MK");
        adminAsCandidate.setIdentityDocumentType("NATIONAL_ID");
        adminAsCandidate.setIdentityDocumentNumber("0101990000000");
        adminAsCandidate = candidates.save(adminAsCandidate);

        user("admin", "Демо администратор", "admin@finki.ukim.mk", "CANDIDATE", adminAsCandidate, true);

        // Ана, already on the конечна листа under Билјана, so the mentor's subject
        // selection screen has something to work on the moment the app starts. Without
        // her, seeing that screen would mean walking the whole admission flow by hand.
        //
        // Written with the status set directly rather than through
        // ApplicationTransitionService: the transitions each have their own
        // preconditions (documents, eligibility, ranking, lists) and driving all of them
        // here would make the seeder a second implementation of the workflow. A seeder
        // is the one place that is legitimate — it is not application code changing a
        // status, it is a fixture. V2's guard governs UPDATEs, so an INSERT at
        // FINAL_ACCEPTED is accepted.
        Application anaApplication = new Application();
        anaApplication.setCandidate(ana);
        anaApplication.setCallStudyProgram(kniCsp);
        anaApplication.setStatus("FINAL_ACCEPTED");
        anaApplication.setApplicationCode("КНИ-" + dates.academicYear().substring(0, 4) + "-001");
        anaApplication.setSubmittedAt(dates.submittedAt());
        anaApplication.setProposedMentorId(biljana.getId());
        anaApplication.setResearchInterest("Федерирано машинско учење во здравството.");
        applications.save(anaApplication);

        seedSlice8(dates, kni, kniCsp, biljana, koordinator);
    }

    /**
     * A42.0c — Art. 42 demo data: an enrolled doctoral student, two more accredited mentors
     * with accounts (a seminar commission has three members, Art. 42(2)), and a КОНФ-1 open
     * for applications next to a СЕМ-1 still in DRAFT, so /activities and /my/activities
     * have something to show.
     */
    private void seedSlice8(Timeline dates, StudyProgram kni, CallStudyProgram kniCsp, Mentor biljana, AppUser koordinator) {
        demoMentor("Марјан", "Гушев", "marjan.gusev@finki.ukim.mk", "mentor2");
        demoMentor("Катерина", "Здравкова", "katerina.zdravkova@finki.ukim.mk", "mentor3");

        Candidate marko = new Candidate();
        marko.setFirstName("Марко");
        marko.setLastName("Николов");
        marko.setEmail("marko@example.mk");
        marko.setDateOfBirth(LocalDate.of(1997, 9, 3));
        marko.setCitizenship("MK");
        marko.setIdentityDocumentType("NATIONAL_ID");
        marko.setIdentityDocumentNumber("0309997450021");
        marko = candidates.save(marko);
        user("student", "Марко Николов", "marko@example.mk", "CANDIDATE", marko);

        // Admitted like Ана, then enrolled the real way (Art. 31, 32): the mentor's final
        // consent, the договор signed by all three parties, and the student's confirmation.
        Application markoApplication = new Application();
        markoApplication.setCandidate(marko);
        markoApplication.setCallStudyProgram(kniCsp);
        markoApplication.setStatus("FINAL_ACCEPTED");
        markoApplication.setApplicationCode("КНИ-" + dates.academicYear().substring(0, 4) + "-002");
        markoApplication.setSubmittedAt(dates.submittedAt());
        markoApplication.setProposedMentorId(biljana.getId());
        markoApplication.setResearchInterest("Графовски невронски мрежи за откривање измами.");
        markoApplication = applications.saveAndFlush(markoApplication);

        mk.ukim.finki.phd.model.admission.MentorConsent consent = new mk.ukim.finki.phd.model.admission.MentorConsent();
        consent.setApplication(markoApplication);
        consent.setMentor(biljana);
        consent.setStage("FINAL");
        consent.setGranted(true);
        consents.saveAndFlush(consent);

        Long appId = markoApplication.getId();
        enrollment.generateContract(appId, "student", null);
        enrollment.sign(appId, mk.ukim.finki.phd.model.enumerations.ActorRole.CANDIDATE, "student");
        enrollment.sign(appId, koordinator.actorRole(), koordinator.getUsername());
        enrollment.sign(appId, mk.ukim.finki.phd.model.enumerations.ActorRole.valueOf("DEAN"), "dekan");
        var student = enrollment.enroll(appId, "student");
        studentStatuses.recordSemester(student.getId(), (short) 2, "Запишан втор семестар",
                koordinator.actorRole(), koordinator.getUsername());

        java.util.Map<String, mk.ukim.finki.phd.model.activities.ActivityDefinition> byCode = new java.util.HashMap<>();
        // The obligations are shared by every programme (V79): one КОНФ-1, one СЕМ-1, ...
        activityDefinitions.findAllOrdered().forEach(d -> byCode.put(d.getCode(), d));

        mk.ukim.finki.phd.model.activities.ActivityEvent konf1 = new mk.ukim.finki.phd.model.activities.ActivityEvent();
        konf1.setDefinition(byCode.get("КОНФ-1"));
        konf1.setAcademicYear(dates.academicYear());
        konf1 = activityEvents.saveAndFlush(konf1);
        konf1.setSubmissionDeadline(Instant.now().plus(java.time.Duration.ofDays(30)));
        eventTransitions.transition(konf1.getId(), mk.ukim.finki.phd.model.enumerations.ActivityEventStatus.OPEN,
                koordinator.actorRole(), koordinator.getUsername(), null);

        // Марко has applied to it, so the organiser's intake has something to check.
        Long markoKonf1 = activitySubmissions.startDraft(konf1.getId(), "Преглед на литературата за графовски невронски мрежи", "student");
        activitySubmissions.submit(markoKonf1, "student");

        mk.ukim.finki.phd.model.activities.ActivityEvent sem1 = new mk.ukim.finki.phd.model.activities.ActivityEvent();
        sem1.setDefinition(byCode.get("СЕМ-1"));
        sem1.setAcademicYear(dates.academicYear());
        activityEvents.save(sem1);
    }

    /** An accredited mentor from V57's Табела 8.1, given an e-mail and an account. */
    private void demoMentor(String firstName, String lastName, String email, String username) {
        Professor professor = professors.findByFirstNameAndLastName(firstName, lastName)
                .orElseThrow(() -> new IllegalStateException("V23/V57 should have seeded " + firstName + " " + lastName));
        professor.setEmail(email);
        professor = professors.save(professor);
        Mentor mentor = mentors.findByProfessor(professor)
                .orElseThrow(() -> new IllegalStateException("V57 should have seeded " + firstName + " " + lastName + " as a mentor"));
        mentorUser(username, mentor);
    }

    private StudyProgram studyProgram(String code, String name, String nameEn) {
        StudyProgram sp = new StudyProgram();
        sp.setCode(code);
        sp.setName(name);
        sp.setNameEn(nameEn);
        sp.setDurationYears((short) 3);
        sp.setTotalEcts(new BigDecimal("180"));
        sp.setActive(true);
        return studyPrograms.save(sp);
    }

    /** The minimal list from the specification; two mandatory so the demo stays quick. */
    private void requiredDocuments(CallStudyProgram csp) {
        required(csp, "APPLICATION_FORM", true);
        required(csp, "CV", true);
        required(csp, "DIPLOMA", false);
        required(csp, "TRANSCRIPT", false);
        required(csp, "ENGLISH_PROOF", false);
    }

    private void required(CallStudyProgram csp, String documentTypeCode, boolean mandatory) {
        CallStudyProgramRequiredDocument rd = new CallStudyProgramRequiredDocument();
        rd.setCallStudyProgramId(csp.getId());
        rd.setDocumentTypeCode(documentTypeCode);
        rd.setMandatory(mandatory);
        requiredDocuments.save(rd);
    }

    private CallStudyProgram callStudyProgram(Call call, StudyProgram sp, int slots, BigDecimal gpaException) {
        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(call);
        csp.setStudyProgram(sp);
        csp.setAvailableSlots(slots);
        csp.setTuitionAmount(new BigDecimal("60000"));
        csp.setTuitionCurrency("MKD");
        csp.setEctsMin(new BigDecimal("300"));
        csp.setEctsMinIntegrated(new BigDecimal("360"));
        csp.setGpaMin(new BigDecimal("8.00"));
        csp.setGpaMinException(gpaException);
        // Art. 21 (V48): the exception comes with the совет's own conditions.
        csp.setGpaExceptionConditions(gpaException == null ? null
                : "Најмалку еден објавен научен труд од областа на студиската програма.");
        csp.setGpaExceptionConditionsEn(gpaException == null ? null
                : "At least one published research paper in the field of the study programme.");
        csp.setEnglishLevelMin("B2");
        // studyDurationYears left null: this конкурс states no duration of its own, so the
        // programme's three years stand (Art. 20(5), V15).
        csp.setAdmissionConditions("""
                Завршен втор циклус со најмалку 300 ЕКТС од прв и втор циклус збирно, \
                просечен успех од најмалку 8.00 (посебно по циклус), и познавање \
                англиски јазик на ниво Б2.""");
        csp.setAdmissionConditionsEn("""
                Completed second cycle with at least 300 ECTS across the first and second \
                cycles combined, a grade point average of at least 8.00 (in each cycle), and \
                English at level B2.""");
        return callStudyPrograms.save(csp);
    }

    private void accredit(CallStudyProgram csp, Mentor mentor, int slots) {
        mk.ukim.finki.phd.model.common.CallStudyProgramMentor cspm =
                new mk.ukim.finki.phd.model.common.CallStudyProgramMentor();
        cspm.setCallStudyProgramId(csp.getId());
        cspm.setMentorId(mentor.getId());
        cspm.setSlots(slots);
        accreditedMentors.save(cspm);
    }

    private void mentorUser(String username, Mentor mentor) {
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(encoder.encode(DEMO_PASSWORD));
        u.setFullName(mentor.displayName());
        u.setEmail(mentor.getEmail());
        u.setRole("MENTOR");
        u.setMentor(mentor);
        u.setActive(true);
        u.setCanActAsAnyRole(false);
        users.save(u);
    }

    private AppUser user(String username, String fullName, String email, String role, Candidate candidate) {
        return user(username, fullName, email, role, candidate, false);
    }

    private AppUser user(String username, String fullName, String email, String role,
                         Candidate candidate, boolean canActAsAnyRole) {
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(encoder.encode(DEMO_PASSWORD));
        u.setFullName(fullName);
        u.setEmail(email);
        u.setRole(role);
        u.setCandidate(candidate);
        u.setActive(true);
        u.setCanActAsAnyRole(canActAsAnyRole);
        return users.save(u);
    }

    /** The demo конкурс's dates. */
    record Timeline(String academicYear, LocalDate publishedOn, LocalDate teachingStartsOn,
                    Instant submissionDeadline, Instant preliminaryListDate, Instant appealDeadline,
                    Instant appealDecisionDeadline, Instant finalListDate, Instant enrollmentDeadline,
                    Instant submittedAt) {
    }

    /**
     * Derived from {@code today} so the demo seeds on any day: the конкурс of the current
     * academic year (starting 1 October, published 1 March — Art. 20(4)'s five months),
     * still open for applications, with the рокови spaced as before.
     */
    static Timeline timeline(LocalDate today) {
        int start = today.getMonthValue() >= 10 ? today.getYear() : today.getYear() - 1;
        LocalDate teachingStartsOn = LocalDate.of(start, 10, 1);
        Instant submissionDeadline = today.plusMonths(2).atTime(21, 59).toInstant(ZoneOffset.UTC);
        return new Timeline(start + "/" + (start + 1), teachingStartsOn.minusMonths(7), teachingStartsOn,
                submissionDeadline,
                submissionDeadline.plus(Duration.ofDays(15)),
                submissionDeadline.plus(Duration.ofDays(25)),
                submissionDeadline.plus(Duration.ofDays(38)),   // Art. 30: the совет decides the приговори
                submissionDeadline.plus(Duration.ofDays(41)),
                submissionDeadline.plus(Duration.ofDays(74)),
                today.atStartOfDay(ZoneOffset.UTC).toInstant());
    }
}
