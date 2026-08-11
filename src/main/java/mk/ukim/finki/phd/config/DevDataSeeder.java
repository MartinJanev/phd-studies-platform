package mk.ukim.finki.phd.config;

import mk.ukim.finki.phd.model.AppUser;
import mk.ukim.finki.phd.model.Call;
import mk.ukim.finki.phd.model.CallStudyProgram;
import mk.ukim.finki.phd.model.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.Candidate;
import mk.ukim.finki.phd.model.Mentor;
import mk.ukim.finki.phd.model.StudyProgram;
import mk.ukim.finki.phd.repository.AppUserRepository;
import mk.ukim.finki.phd.repository.CallRepository;
import mk.ukim.finki.phd.repository.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.CandidateRepository;
import mk.ukim.finki.phd.repository.MentorRepository;
import mk.ukim.finki.phd.repository.StudyProgramRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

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

    private final StudyProgramRepository studyPrograms;
    private final CallRepository calls;
    private final CallStudyProgramRepository callStudyPrograms;
    private final CandidateRepository candidates;
    private final AppUserRepository users;
    private final MentorRepository mentors;
    private final mk.ukim.finki.phd.repository.CallStudyProgramMentorRepository accreditedMentors;
    private final mk.ukim.finki.phd.repository.CallStudyProgramRequiredDocumentRepository requiredDocuments;
    private final PasswordEncoder encoder;

    public DevDataSeeder(StudyProgramRepository studyPrograms, CallRepository calls,
                         CallStudyProgramRepository callStudyPrograms, CandidateRepository candidates,
                         AppUserRepository users, MentorRepository mentors, PasswordEncoder encoder,
                         mk.ukim.finki.phd.repository.CallStudyProgramRequiredDocumentRepository requiredDocuments,
                         mk.ukim.finki.phd.repository.CallStudyProgramMentorRepository accreditedMentors) {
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
        call.setAcademicYear("2026/2027");
        call.setName("Конкурс за запишување на трет циклус студии 2026/2027");
        call.setNameEn("Call for third-cycle studies 2026/2027");
        call.setStatus("DRAFT");
        call.setOrganizerUnit("Факултет за информатички науки и компјутерско инженерство, УКИМ");
        call.setSelectionCriteria("""
                Просечен успех од претходно завршеното образование (60%), \
                релевантност на истражувачкиот интерес за студиската програма (25%), \
                и претходно истражувачко искуство (15%).""");
        call.setTeachingStartsOn(LocalDate.of(2026, 10, 1));
        call.setSubmissionDeadline(Instant.parse("2026-12-31T21:59:00Z"));
        call.setPreliminaryListDate(Instant.parse("2027-01-15T10:00:00Z"));
        call.setAppealDeadline(Instant.parse("2027-01-25T21:59:00Z"));
        call.setFinalListDate(Instant.parse("2027-02-10T10:00:00Z"));
        call.setEnrollmentDeadline(Instant.parse("2027-03-15T21:59:00Z"));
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
        user("koordinator", "Координатор", "koordinator@finki.ukim.mk", "COORDINATOR", null);
        user("sovet", "Совет на студиската програма", "sovet@finki.ukim.mk", "SP_COUNCIL", null);
        user("strucen", "Стручен совет", "strucen@ukim.mk", "DOCTORAL_BOARD", null);

        // A mentor, with an account so they can grant their own consent (Art. 31).
        Mentor biljana = new Mentor();
        biljana.setFirstName("Билјана");
        biljana.setLastName("Тојтовска Рибарски");
        biljana.setEmail("biljana.tojtovska@finki.ukim.mk");
        biljana.setAcademicTitle("проф. д-р");
        biljana.setActive(true);
        biljana = mentors.save(biljana);
        mentorUser("mentor", biljana);

        // Accredit her for both programmes so a candidate has someone to propose
        // (Art. 20(3): the конкурс is tied to a list of accredited mentors with places).
        accredit(infCsp, biljana, 3);
        accredit(kniCsp, biljana, 3);

        // Now the конкурс can go out (V15). The publication date is set explicitly rather
        // than via CallService.advance(): Art. 20(4) wants five months' notice, and a demo
        // конкурс whose teaching starts this October could not be published today.
        call.setStatus("PUBLISHED");
        call.setPublishedOn(LocalDate.of(2026, 3, 1));
        calls.save(call);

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
        csp.setEnglishLevelMin("B2");
        // studyDurationYears left null: this конкурс states no duration of its own, so the
        // programme's three years stand (Art. 20(5), V15).
        csp.setAdmissionConditions("""
                Завршен втор циклус со најмалку 300 ЕКТС од прв и втор циклус збирно, \
                просечен успех од најмалку 8.00 (посебно по циклус), и познавање \
                англиски јазик на ниво Б2.""");
        return callStudyPrograms.save(csp);
    }

    private void accredit(CallStudyProgram csp, Mentor mentor, int slots) {
        mk.ukim.finki.phd.model.CallStudyProgramMentor cspm =
                new mk.ukim.finki.phd.model.CallStudyProgramMentor();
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

    private void user(String username, String fullName, String email, String role, Candidate candidate) {
        user(username, fullName, email, role, candidate, false);
    }

    private void user(String username, String fullName, String email, String role,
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
        users.save(u);
    }
}
